package org.opengenesis.owner

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opengenesis.core.ReleaseCheck
import org.opengenesis.core.ReleaseInfo
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class Available(val release: ReleaseInfo) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

/**
 * Manual-only, zero-permission GitHub Releases update checker (Option 2: Play-Store safe).
 * Queries GitHub's public /releases/latest API over HTTPS with tight timeouts for weak-signal resilience,
 * never polls in the background, and hands off download/install to the user's browser.
 */
internal object UpdateChecker {
    private const val TIMEOUT_MS = 8_000
    private const val MAX_BODY_BYTES = 128 * 1024

    suspend fun checkLatest(installedVersion: String): UpdateCheckState = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(ReleaseCheck.LATEST_RELEASE_API_URL)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "OpenGenesis-Android/$installedVersion")
            }
            val code = conn.responseCode
            when (code) {
                200 -> {
                    val body = conn.inputStream.use { stream ->
                        val buf = ByteArray(4096)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val n = stream.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_BODY_BYTES) return@withContext UpdateCheckState.Error(
                                "GitHub's response was too large to check. Try again later."
                            )
                            out.write(buf, 0, n)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                    val abi = Build.SUPPORTED_ABIS.firstOrNull()?.let {
                        if (it.contains("arm64", ignoreCase = true)) "arm64" else it
                    } ?: "arm64"
                    val info = ReleaseCheck.parseGithubLatestRelease(body, preferredAbi = abi)
                        ?: return@withContext UpdateCheckState.Error("Couldn't read release details. Tap to retry.")
                    if (ReleaseCheck.isNewerVersion(installedVersion, info.versionName)) {
                        UpdateCheckState.Available(info)
                    } else {
                        UpdateCheckState.UpToDate(installedVersion)
                    }
                }
                404 -> UpdateCheckState.Error("No public release was found. Try again later.")
                403, 429 -> UpdateCheckState.Error("GitHub rate limit reached. Try again later.")
                else -> UpdateCheckState.Error("GitHub unavailable (HTTP $code). Tap to retry.")
            }
        } catch (_: IOException) {
            UpdateCheckState.Error("Couldn't reach GitHub. Check signal and tap to retry.")
        } catch (_: Exception) {
            UpdateCheckState.Error("Update check failed. Tap to retry.")
        } finally {
            conn?.disconnect()
        }
    }
}
