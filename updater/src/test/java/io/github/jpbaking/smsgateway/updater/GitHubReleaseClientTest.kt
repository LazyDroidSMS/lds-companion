package io.github.jpbaking.smsgateway.updater

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class GitHubReleaseClientTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var client: GitHubReleaseClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = GitHubReleaseClient(
            userAgent = "lazy-droid-sms/test",
            apiBaseUrl = server.url("").toString().trimEnd('/'),
            allowCleartext = true,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun parsesSha256Sums() {
        val gwHash = "a".repeat(64)
        val compHash = "B".repeat(64)
        val parsed = GitHubReleaseClient.parseSha256Sums(
            """
            $gwHash  lazy-droid-sms-v1.0.0.apk
            $compHash *lds-companion-v1.0.0.apk
            # comment line
            malformed line
            """.trimIndent(),
        )
        assertEquals(gwHash, parsed["lazy-droid-sms-v1.0.0.apk"])
        assertEquals(compHash.lowercase(), parsed["lds-companion-v1.0.0.apk"])
        assertEquals(2, parsed.size)
    }

    @Test
    fun fetchesLatestReleaseAndMatchesAppSpecificApkWithChecksum() = runBlocking {
        val apkBytes = "fake-apk-payload-bytes".toByteArray()
        val expectedHash = sha256(apkBytes)
        val base = server.url("").toString().trimEnd('/')

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "tag_name": "v1.2.0",
                  "html_url": "https://github.com/LazyDroidSMS/lazy-droid-sms/releases/tag/v1.2.0",
                  "body": "Bug fixes and improvements",
                  "draft": false,
                  "prerelease": false,
                  "assets": [
                    {
                      "name": "lazy-droid-sms-v1.2.0.apk",
                      "browser_download_url": "$base/download/lazy-droid-sms-v1.2.0.apk",
                      "size": ${apkBytes.size}
                    },
                    {
                      "name": "lds-companion-v1.2.0.apk",
                      "browser_download_url": "$base/download/lds-companion-v1.2.0.apk",
                      "size": ${apkBytes.size}
                    },
                    {
                      "name": "SHA256SUMS.txt",
                      "browser_download_url": "$base/download/SHA256SUMS.txt",
                      "size": 120
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                "$expectedHash  lazy-droid-sms-v1.2.0.apk\n",
            ),
        )

        val result = client.fetchLatestRelease(
            owner = "jpbaking",
            repo = "lazy-droid-sms",
            apkAssetPrefix = "lazy-droid-sms-",
        )
        assertTrue(result is LatestReleaseResult.Found)
        val release = (result as LatestReleaseResult.Found).release
        assertEquals("v1.2.0", release.tagName)
        assertEquals("1.2.0", release.versionName)
        assertEquals("lazy-droid-sms-v1.2.0.apk", release.assetName)
        assertEquals(expectedHash, release.expectedSha256)
        assertEquals("Bug fixes and improvements", release.notes)
    }

    @Test
    fun returnsNoPublishedReleaseOn404OrPrerelease() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
        assertEquals(
            LatestReleaseResult.NoPublishedRelease,
            client.fetchLatestRelease("LazyDroidSMS", "lazy-droid-sms", "lazy-droid-sms-"),
        )

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"tag_name":"v1.0.0-beta.1","draft":false,"prerelease":true,"assets":[]}""",
            ),
        )
        assertEquals(
            LatestReleaseResult.NoPublishedRelease,
            client.fetchLatestRelease("LazyDroidSMS", "lazy-droid-sms", "lds-companion-"),
        )
    }

    @Test
    fun downloadsApkFollowingRedirectAndVerifiesSha256() = runBlocking {
        val apkBytes = "signed-apk-content-1234567890".toByteArray()
        val expectedHash = sha256(apkBytes)
        val base = server.url("").toString().trimEnd('/')

        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "$base/cdn/app.apk"),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(apkBytes)),
        )

        val dest = File(tempFolder.root, "lazy-droid-sms-v1.2.0.apk")
        var lastDownloaded = 0L
        val verified = client.downloadApk(
            url = "$base/download/app.apk",
            destination = dest,
            expectedSha256 = expectedHash,
        ) { downloaded, _ -> lastDownloaded = downloaded }

        assertTrue(verified)
        assertEquals(apkBytes.size.toLong(), lastDownloaded)
        assertTrue(dest.isFile)
        assertEquals(apkBytes.toList(), dest.readBytes().toList())
    }

    @Test
    fun rejectsMismatchedSha256AndCleansUpTempFile() = runBlocking {
        val apkBytes = "corrupted-apk-content".toByteArray()
        val base = server.url("").toString().trimEnd('/')

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(apkBytes)),
        )

        val dest = File(tempFolder.root, "bad.apk")
        var failed = false
        try {
            client.downloadApk(
                url = "$base/download/bad.apk",
                destination = dest,
                expectedSha256 = "0".repeat(64),
            ) { _, _ -> }
        } catch (e: UpdateException) {
            failed = e.message?.contains("SHA-256") == true
        }

        assertTrue(failed)
        assertFalse(dest.exists())
        assertFalse(File(tempFolder.root, "bad.apk.tmp").exists())
    }

    @Test
    fun refusesToDownloadWithoutAChecksum() {
        val dest = File(tempFolder.root, "unchecked.apk")
        assertThrows(UpdateException::class.java) {
            runBlocking { client.downloadApk("${server.url("/unchecked.apk")}", dest, expectedSha256 = null) { _, _ -> } }
        }
        assertEquals(0, server.requestCount)
        assertFalse(dest.exists())
    }

    @Test
    fun aChecksumFileThatCannotBeReadIsAnError() {
        val base = server.url("").toString().trimEnd('/')
        server.enqueue(
            MockResponse().setBody(
                """{"tag_name":"v1.2.0","assets":[
                  {"name":"lazy-droid-sms-v1.2.0.apk","browser_download_url":"$base/a.apk"},
                  {"name":"SHA256SUMS.txt","browser_download_url":"$base/sums"}]}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(503))
        assertThrows(UpdateException::class.java) {
            runBlocking { client.fetchLatestRelease("o", "r", "lazy-droid-sms-") }
        }
    }

    @Test
    fun aFileListedTwiceInTheChecksumsIsAnError() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        for (sums in listOf("$a  app.apk\n$b  app.apk", "$a  app.apk\n$a  app.apk", "$a  app.apk\n$b *./dist/app.apk")) {
            assertThrows(sums, UpdateException::class.java) { GitHubReleaseClient.parseSha256Sums(sums) }
        }
    }

    @Test
    fun onlyPagesOnGitHubAreSafeReleaseUrls() {
        assertTrue(GitHubReleaseClient.isSafeReleaseUrl("https://github.com/LazyDroidSMS/lazy-droid-sms/releases/tag/v1.2.0"))
        assertTrue(GitHubReleaseClient.isSafeReleaseUrl(ApkInstaller.latestReleaseUrl("LazyDroidSMS", "lazy-droid-sms")))
        for (url in listOf(
            "",
            "javascript:alert(1)//https://github.com/",
            "intent://github.com/#Intent;scheme=https;end",
            "file:///sdcard/a.html",
            "http://github.com/a/b",
            "https://github.com.example.com/a",
            "https://github.com@example.com/a",
            "https://example.com/https://github.com/",
            "https://github.com/a b",
            "https://github.com/a\nb",
            " https://github.com/a",
        )) {
            assertFalse(url, GitHubReleaseClient.isSafeReleaseUrl(url))
        }
    }

    @Test
    fun onlyPlainFileNamesAreSafeAssetNames() {
        assertTrue(GitHubReleaseClient.isSafeAssetName("lazy-droid-sms-v1.2.0-beta.1.apk"))
        for (name in listOf("", "  ", "a/b.apk", "/a.apk", "a\\b.apk", "..", "../a.apk", "a..apk", "a\u0000.apk", "a\n.apk")) {
            assertFalse(name, GitHubReleaseClient.isSafeAssetName(name))
        }
    }

    @Test
    fun anUnsafeReleasePageIsReplacedWithTheNewestRelease() = runBlocking {
        for (url in listOf("javascript:alert(1)", "https://example.com/", "")) {
            server.enqueue(MockResponse().setBody(releaseJson("app-v1.2.0.apk", htmlUrl = url)))
            val found = client.fetchLatestRelease("o", "r", "app-") as LatestReleaseResult.Found
            assertEquals("https://github.com/o/r/releases/latest", found.release.htmlUrl)
        }
    }

    @Test
    fun anApkNameThatLeavesTheFolderIsAnError() {
        server.enqueue(MockResponse().setBody(releaseJson("app-/../../files/x.apk")))
        val error = assertThrows(UpdateException::class.java) { runBlocking { client.fetchLatestRelease("o", "r", "app-") } }
        assertTrue(error.message, error.message!!.contains("unsafe file name"))
    }

    @Test
    fun aResponseIsReadUpToTheLimitAndNoFurther() {
        assertEquals(1024 * 1024, GitHubReleaseClient.MAX_TEXT_BYTES)
        val body = releaseJson("app-v1.2.0.apk")
        // Spaces after JSON are allowed, so only the size can be what's wrong.
        val padded = body + " ".repeat(GitHubReleaseClient.MAX_TEXT_BYTES - body.length)

        server.enqueue(MockResponse().setChunkedBody(padded, 8192))
        assertTrue(runBlocking { client.fetchLatestRelease("o", "r", "app-") } is LatestReleaseResult.Found)

        server.enqueue(MockResponse().setChunkedBody("$padded ", 8192))
        val error = assertThrows(UpdateException::class.java) { runBlocking { client.fetchLatestRelease("o", "r", "app-") } }
        assertTrue(error.message, error.message!!.contains("too large"))
    }

    @Test
    fun anApkOverTheLimitIsRefusedWithOrWithoutAStatedSize() {
        assertEquals(100L * 1024 * 1024, GitHubReleaseClient.MAX_APK_BYTES)
        val small = GitHubReleaseClient("test", allowCleartext = true, maxApkBytes = 50_000)
        val dest = File(tempFolder.root, "big.apk")
        fun download(bytes: ByteArray) =
            runBlocking { small.downloadApk("${server.url("/big.apk")}", dest, sha256(bytes)) { _, _ -> } }

        val allowed = ByteArray(50_000) { 1 }
        server.enqueue(MockResponse().setChunkedBody(okio.Buffer().write(allowed), 8192))
        assertTrue(download(allowed))
        dest.delete()

        val tooBig = ByteArray(50_001) { 1 }
        for (response in listOf(
            MockResponse().setBody(okio.Buffer().write(tooBig)),
            MockResponse().setChunkedBody(okio.Buffer().write(tooBig), 8192),
        )) {
            server.enqueue(response)
            val error = assertThrows(UpdateException::class.java) { download(tooBig) }
            assertTrue(error.message, error.message!!.contains("larger than"))
            assertFalse(dest.exists())
            assertFalse(File(tempFolder.root, "big.apk.tmp").exists())
        }
    }

    @Test
    fun hashesAFile() {
        val bytes = ByteArray(40_000) { it.toByte() }
        val file = tempFolder.newFile().apply { writeBytes(bytes) }
        assertEquals(sha256(bytes), GitHubReleaseClient.sha256Of(file))
    }

    private fun releaseJson(apkName: String, htmlUrl: String = "https://github.com/o/r/releases/tag/v1.2.0") =
        """{"tag_name":"v1.2.0","html_url":"$htmlUrl","assets":[{"name":"$apkName","browser_download_url":"https://example.com/a.apk"}]}"""

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
