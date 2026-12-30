package org.opengenesis.core

import org.junit.Assert.*
import org.junit.Test

class ReleaseCheckTest {
    @Test fun singleApkMustMatchDeviceOrUseUniversalNaming() {
        val repo = ReleaseCheck.REPO_WEB_PREFIX
        val page = "${repo}releases/tag/v0.8.2"
        fun select(name: String): String? {
            val url = "${repo}releases/download/v0.8.2/$name"
            val json = """{"tag_name":"v0.8.2","html_url":"$page","assets":[{"name":"$name","browser_download_url":"$url"}]}"""
            return ReleaseCheck.parseGithubLatestRelease(json, "x86_64")?.downloadUrl
        }
        assertEquals(page, select("OpenGenesis-0.8.2-arm64-v8a.apk"))
        assertTrue(select("OpenGenesis-0.8.2.apk")!!.endsWith("/OpenGenesis-0.8.2.apk"))
        assertTrue(select("OpenGenesis-0.8.2-x86_64.apk")!!.endsWith("-x86_64.apk"))
    }

    @Test fun comparesSemanticVersionsAccurately() {
        assertTrue(ReleaseCheck.isNewerVersion("0.8.1", "0.8.2"))
        assertTrue(ReleaseCheck.isNewerVersion("0.8.1", "v0.8.2"))
        assertTrue(ReleaseCheck.isNewerVersion("0.8.9", "0.10.0"))
        assertTrue(ReleaseCheck.isNewerVersion("0.8.1-beta.1", "0.8.1"))
        assertFalse(ReleaseCheck.isNewerVersion("0.8.1", "v0.8.1"))
        assertFalse(ReleaseCheck.isNewerVersion("0.8.2", "v0.8.1"))
        assertFalse(ReleaseCheck.isNewerVersion("0.8.1", "v0.8.1-rc1"))
    }

    @Test fun parsesValidGithubReleaseAndPrefersMatchingApkAsset() {
        val json = """
            {
              "tag_name": "v0.8.2",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.8.2",
              "body": "## Highlights\n- Improved living efficiency graph\n- Faster weak-signal sync\nsha256: abcdef",
              "assets": [
                {"name": "OpenGenesis-v0.8.2-x86_64.apk", "browser_download_url": "https://github.com/MentallyQuill/OpenGenesis/releases/download/v0.8.2/OpenGenesis-v0.8.2-x86_64.apk"},
                {"name": "OpenGenesis-v0.8.2-arm64.apk", "browser_download_url": "https://github.com/MentallyQuill/OpenGenesis/releases/download/v0.8.2/OpenGenesis-v0.8.2-arm64.apk"}
              ]
            }
        """.trimIndent()
        val info = requireNotNull(ReleaseCheck.parseGithubLatestRelease(json, preferredAbi = "arm64"))
        assertEquals("v0.8.2", info.tagName)
        assertEquals("0.8.2", info.versionName)
        assertTrue(info.downloadUrl.endsWith("OpenGenesis-v0.8.2-arm64.apk"))
        assertTrue(info.releaseNotes.contains("Improved living efficiency graph"))
        assertFalse(info.releaseNotes.contains("sha256"))
    }

    @Test fun fallsBackToReleasePageWhenNoApkAssetExists() {
        val json = """
            {
              "tag_name": "v0.8.2",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.8.2",
              "body": "Bug fixes.",
              "assets": []
            }
        """.trimIndent()
        val info = requireNotNull(ReleaseCheck.parseGithubLatestRelease(json))
        assertEquals("https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.8.2", info.downloadUrl)
    }

    @Test fun rejectsDraftPrereleaseAndForeignUrls() {
        val draft = """{"tag_name":"v0.9.0","draft":true,"prerelease":false,"html_url":"https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0"}"""
        val pre = """{"tag_name":"v0.9.0-rc1","draft":false,"prerelease":true,"html_url":"https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-rc1"}"""
        val foreign = """{"tag_name":"v0.9.0","draft":false,"prerelease":false,"html_url":"https://evil.example/releases/v0.9.0"}"""
        assertNull(ReleaseCheck.parseGithubLatestRelease(draft))
        assertNull(ReleaseCheck.parseGithubLatestRelease(pre))
        assertNull(ReleaseCheck.parseGithubLatestRelease(foreign))
    }
}
