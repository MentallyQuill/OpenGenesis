package org.opengenesis.core

import com.google.gson.JsonParser

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String
)

object ReleaseCheck {
    const val REPO_WEB_PREFIX = "https://github.com/MentallyQuill/OpenGenesis/"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/MentallyQuill/OpenGenesis/releases/latest"

    /**
     * Compares two semantic version strings (e.g. "v0.8.1" vs "0.8.2" or "0.10.0").
     * Returns > 0 if [a] > [b], < 0 if [a] < [b], 0 if equal.
     */
    fun compareSemVer(a: String, b: String): Int {
        fun parseParts(raw: String): Pair<List<Int>, Boolean> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val main = cleaned.substringBefore('-').substringBefore('+')
            val isPre = cleaned.contains('-')
            val nums = main.split('.').map { it.toIntOrNull() ?: 0 }
            return nums to isPre
        }
        val (aNums, aPre) = parseParts(a)
        val (bNums, bPre) = parseParts(b)
        val len = maxOf(aNums.size, bNums.size)
        for (i in 0 until len) {
            val av = aNums.getOrElse(i) { 0 }
            val bv = bNums.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        // Stable release (no prerelease suffix) sorts newer than prerelease of same version
        return when {
            !aPre && bPre -> 1
            aPre && !bPre -> -1
            else -> 0
        }
    }

    fun isNewerVersion(installed: String, candidate: String): Boolean =
        compareSemVer(candidate, installed) > 0

    fun isSafeRepoUrl(url: String?): Boolean =
        !url.isNullOrBlank() && url.startsWith(REPO_WEB_PREFIX)

    fun parseGithubLatestRelease(json: String, preferredAbi: String = "arm64"): ReleaseInfo? {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        if (root.get("draft")?.takeIf { !it.isJsonNull }?.asBoolean == true) return null
        if (root.get("prerelease")?.takeIf { !it.isJsonNull }?.asBoolean == true) return null

        val tag = root.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        if (tag.isBlank()) return null
        val version = tag.removePrefix("v").removePrefix("V")
        val htmlUrl = root.get("html_url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        if (!isSafeRepoUrl(htmlUrl)) return null

        // Collect safe APK asset download URLs from the official repo only
        val apkAssets = mutableListOf<Pair<String, String>>()
        val assetsEl = root.get("assets")
        if (assetsEl != null && assetsEl.isJsonArray) {
            for (el in assetsEl.asJsonArray) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val dl = obj.get("browser_download_url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                if (name.endsWith(".apk", ignoreCase = true) && isSafeRepoUrl(dl)) {
                    apkAssets += name to dl
                }
            }
        }

        // Prefer matching ABI or single universal APK; fall back cleanly to the GitHub Release page
        val chosenUrl = when {
            apkAssets.size == 1 -> apkAssets.first().second
            apkAssets.size > 1 -> {
                apkAssets.firstOrNull { (name, _) -> name.contains(preferredAbi, ignoreCase = true) }?.second
                    ?: apkAssets.firstOrNull { (name, _) -> name.contains("universal", ignoreCase = true) }?.second
                    ?: htmlUrl
            }
            else -> htmlUrl
        }

        val rawBody = root.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val notes = summarizeNotes(rawBody)

        return ReleaseInfo(
            tagName = if (tag.startsWith("v", ignoreCase = true)) tag else "v$version",
            versionName = version,
            releaseNotes = notes,
            downloadUrl = chosenUrl,
            releasePageUrl = htmlUrl
        )
    }

    private fun summarizeNotes(body: String): String {
        val lines = body.lines()
            .map { it.trim().trimStart('#', '-', '*', '•', ' ').trim() }
            .filter { it.isNotBlank() && !it.startsWith("http", ignoreCase = true) && !it.startsWith("sha256", ignoreCase = true) }
            .take(4)
        val joined = lines.joinToString(" · ")
        return when {
            joined.isBlank() -> "New OpenGenesis release published on GitHub."
            joined.length > 220 -> joined.take(217).trimEnd() + "…"
            else -> joined
        }
    }
}
