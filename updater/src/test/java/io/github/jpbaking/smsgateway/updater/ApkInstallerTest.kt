package io.github.jpbaking.smsgateway.updater

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ApkInstallerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun apk(content: String = "apk") = tempFolder.newFile().apply { writeText(content) }

    private fun release(sha256: String?, tag: String = "v1.2.0") = ReleaseInfo(
        tagName = tag,
        versionName = tag.removePrefix("v"),
        htmlUrl = "https://github.com/o/r/releases/tag/$tag",
        notes = "",
        assetName = "app-$tag.apk",
        assetUrl = "https://github.com/o/r/releases/download/$tag/app-$tag.apk",
        assetSizeBytes = 3,
        expectedSha256 = sha256,
    )

    private fun reusable(downloaded: ReleaseInfo, file: File?, wanted: ReleaseInfo) = runBlocking {
        ApkInstaller.reusableApk(PendingUpdate(downloaded, isMajorUpgrade = false, file?.path, verifiedSha256 = true), wanted)
    }

    @Test
    fun aFileIsVerifiedOnlyAgainstItsOwnChecksum() {
        val file = apk()
        val hash = GitHubReleaseClient.sha256Of(file)
        assertTrue(ApkInstaller.verifyFileSha256(file, hash))
        assertTrue(ApkInstaller.verifyFileSha256(file, hash.uppercase()))
        assertFalse(ApkInstaller.verifyFileSha256(file, "0".repeat(64)))
        assertFalse(ApkInstaller.verifyFileSha256(file, null))
        assertFalse(ApkInstaller.verifyFileSha256(file, " "))
        assertFalse(ApkInstaller.verifyFileSha256(File(tempFolder.root, "missing.apk"), hash))
        assertFalse(ApkInstaller.verifyFileSha256(tempFolder.root, hash))
    }

    @Test
    fun aDownloadIsReusedForTheSameRelease() {
        val file = apk()
        val release = release(GitHubReleaseClient.sha256Of(file))
        assertEquals(file, reusable(release, file, release))
    }

    @Test
    fun aDownloadIsNotReusedOnceAnythingDiffers() {
        val file = apk()
        val hash = GitHubReleaseClient.sha256Of(file)
        val release = release(hash)
        assertNull("other tag", reusable(release, file, release(hash, tag = "v1.3.0")))
        assertNull("other checksum", reusable(release, file, release("0".repeat(64))))
        assertNull("no checksum", reusable(release(null), file, release(null)))
        assertNull("nothing downloaded", reusable(release, null, release))
        assertNull("no pending update", runBlocking { ApkInstaller.reusableApk(null, release) })
        file.appendText("changed")
        assertNull("changed file", reusable(release, file, release))
        file.delete()
        assertNull("deleted file", reusable(release, file, release))
    }
}
