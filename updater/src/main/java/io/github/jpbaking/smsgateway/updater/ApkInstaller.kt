package io.github.jpbaking.smsgateway.updater

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface InstallLaunchResult {
    /**
     * PackageInstaller session was committed. On Android 12+ when updating self with
     * `REQUEST_INSTALL_PACKAGES` granted, installation proceeds silently; otherwise Android
     * delivers `STATUS_PENDING_USER_ACTION` to [InstallStatusReceiver].
     */
    data object Committed : InstallLaunchResult

    /** The user must first grant "Install unknown apps" permission for this app. */
    data class NeedsPermission(val settingsIntent: Intent) : InstallLaunchResult

    /** A writable backup folder must be selected so a pre-update backup can run before installing. */
    data object NeedsBackupFolder : InstallLaunchResult

    /** Preparing or committing the install session failed. */
    data class Failed(val message: String) : InstallLaunchResult
}

/**
 * Installs a downloaded APK via Android's [PackageInstaller] session API, requesting unattended
 * self-updates (`USER_ACTION_NOT_REQUIRED`) on Android 12+ when `REQUEST_INSTALL_PACKAGES` is
 * granted, and falling back to opening the GitHub release page otherwise.
 */
object ApkInstaller {
    const val UPDATES_SUBDIR = "updates"

    /**
     * Held while the downloaded APK or its [PendingUpdate] is read, replaced or installed, because
     * [AppUpdater] and [UpdateCheckWorker] share them. It isn't reentrant, and [commitInstallSession]
     * takes it itself.
     */
    internal val cacheMutex = Mutex()

    /** The page of the newest release, for when there is no release to link to. */
    fun latestReleaseUrl(owner: String, repo: String): String = "https://github.com/$owner/$repo/releases/latest"

    fun updatesDir(context: Context): File = File(context.cacheDir, UPDATES_SUBDIR)

    /** Where to save the APK called [assetName]. Throws an [UpdateException] if that isn't a plain file name. */
    internal fun downloadTarget(context: Context, assetName: String): File {
        GitHubReleaseClient.requireSafeAssetName(assetName)
        return File(updatesDir(context), assetName)
    }

    /** Whether [file] can be read and has the SHA-256 [expectedSha256]. False without one to compare with. */
    internal fun verifyFileSha256(file: File, expectedSha256: String?): Boolean {
        if (expectedSha256.isNullOrBlank() || !file.isFile) return false
        return try {
            GitHubReleaseClient.sha256Of(file).equals(expectedSha256, ignoreCase = true)
        } catch (_: IOException) {
            false
        }
    }

    /**
     * The APK that [existing] has downloaded, if it is still the one [release] asks for: the same tag,
     * the same checksum, and a file that matches it. Call it with [cacheMutex] held.
     */
    internal suspend fun reusableApk(existing: PendingUpdate?, release: ReleaseInfo): File? {
        val file = existing?.downloadedFilePath?.let(::File) ?: return null
        if (existing.release.tagName != release.tagName ||
            existing.release.expectedSha256 != release.expectedSha256
        ) return null
        return withContext(Dispatchers.IO) { file.takeIf { verifyFileSha256(it, release.expectedSha256) } }
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens [url] in the user's browser. Returns false if it isn't a GitHub page or there is no browser. */
    fun openReleasePage(context: Context, url: String): Boolean {
        if (!GitHubReleaseClient.isSafeReleaseUrl(url)) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /**
     * Streams [apkFile] into a [PackageInstaller.Session] and commits it, after checking it against
     * [expectedSha256] once more. Without a checksum it isn't installed.
     *
     * The session names this app's own package, so Android refuses an APK of any other app. That
     * includes a published release in a debug build, which has a package name of its own.
     *
     * On Android 12+ (API 31+) with `REQUEST_INSTALL_PACKAGES` granted and
     * `UPDATE_PACKAGES_WITHOUT_USER_ACTION` declared, setting [requireUserAction] to `false`
     * allows unattended self-installation when updating the same package. If user confirmation is
     * still required (Android 9–11 or OEM policy), [InstallStatusReceiver] handles
     * `STATUS_PENDING_USER_ACTION`.
     */
    suspend fun commitInstallSession(
        context: Context,
        apkFile: File,
        expectedSha256: String?,
        requireUserAction: Boolean = false,
        interactive: Boolean = true,
        appName: String = "App",
        releaseTag: String = "",
        releaseUrl: String,
    ): InstallLaunchResult = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            verifyAndCommit(
                context.applicationContext,
                apkFile,
                expectedSha256,
                requireUserAction,
                interactive,
                appName,
                releaseTag,
                releaseUrl,
            )
        }
    }

    private fun verifyAndCommit(
        appContext: Context,
        apkFile: File,
        expectedSha256: String?,
        requireUserAction: Boolean,
        interactive: Boolean,
        appName: String,
        releaseTag: String,
        releaseUrl: String,
    ): InstallLaunchResult {
        if (!apkFile.isFile) {
            return InstallLaunchResult.Failed(
                "Downloaded APK is no longer available. Download it again.",
            )
        }
        if (!canRequestPackageInstalls(appContext)) {
            return InstallLaunchResult.NeedsPermission(
                unknownSourcesSettingsIntent(appContext),
            )
        }

        if (!verifyFileSha256(apkFile, expectedSha256)) {
            return InstallLaunchResult.Failed(
                "Downloaded APK failed SHA-256 checksum verification. Download it again.",
            )
        }

        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(appContext.packageName)
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(
                    if (requireUserAction) {
                        PackageInstaller.SessionParams.USER_ACTION_REQUIRED
                    } else {
                        PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                    },
                )
            }
        }

        var sessionId = -1
        var session: PackageInstaller.Session? = null
        return try {
            sessionId = installer.createSession(params)
            session = installer.openSession(sessionId)

            apkFile.inputStream().use { input ->
                session.openWrite("base.apk", 0L, apkFile.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }

            // Explicit intent + FLAG_MUTABLE is required so PackageInstaller can attach
            // EXTRA_STATUS / EXTRA_INTENT on Android 12+ (and explicit is required on API 34+).
            val callbackIntent = Intent(appContext, InstallStatusReceiver::class.java).apply {
                putExtra(InstallStatusReceiver.EXTRA_INTERACTIVE, interactive)
                putExtra(InstallStatusReceiver.EXTRA_APP_NAME, appName)
                putExtra(InstallStatusReceiver.EXTRA_RELEASE_TAG, releaseTag)
                putExtra(InstallStatusReceiver.EXTRA_RELEASE_URL, releaseUrl)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(appContext, sessionId, callbackIntent, flags)

            session.commit(pendingIntent.intentSender)
            InstallLaunchResult.Committed
        } catch (e: Exception) {
            if (sessionId >= 0) {
                runCatching { installer.abandonSession(sessionId) }
            }
            InstallLaunchResult.Failed("Could not start install: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            runCatching { session?.close() }
        }
    }

    /** Deletes any previously downloaded APK or temp files from the updates cache directory. */
    fun clearCache(context: Context) {
        val dir = updatesDir(context)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { it.delete() }
    }
}
