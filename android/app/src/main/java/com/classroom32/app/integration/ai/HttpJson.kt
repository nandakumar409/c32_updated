package com.classroom32.app.integration.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Minimal HTTPS JSON client built on the platform's HttpURLConnection, so no networking library is needed.
 * HTTPS only, host allowlist, no redirects, short timeouts, capped response size, and no error bodies are shown or logged.
 */
object HttpJson {
    const val MAX_RESPONSE = 256 * 1024
    private val builtinHosts = setOf(
        "api.openai.com", "api.anthropic.com", "generativelanguage.googleapis.com", "api.groq.com"
    )

    /** Built-in hosts plus the one host the user approved on the consent screen. */
    fun allowedHosts(baseUrl: String): Set<String> {
        val host = try { URI(baseUrl).host?.lowercase() } catch (e: Exception) { null }
        return if (host == null) builtinHosts else builtinHosts + host
    }

    suspend fun post(url: String, headers: Map<String, String>, body: String, allowedHosts: Set<String>): AiResult =
        withContext(Dispatchers.IO) {
            val uri = try { URI(url) } catch (e: Exception) { return@withContext AiResult.Fail("The provider address is not valid.") }
            if (uri.scheme != "https") return@withContext AiResult.Fail("Only https:// addresses are allowed.")
            val host = uri.host?.lowercase() ?: return@withContext AiResult.Fail("The provider address is not valid.")
            if (host !in allowedHosts) return@withContext AiResult.Fail("This host is not approved.")
            var conn: HttpURLConnection? = null
            try {
                conn = (uri.toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    for ((k, v) in headers) setRequestProperty(k, v)
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val hint = if (code == 401 || code == 403) " Check your API key." else ""
                    return@withContext AiResult.Fail("The provider returned HTTP $code.$hint")
                }
                AiResult.Ok(readCapped(conn.inputStream))
            } catch (e: IOException) {
                AiResult.Fail("Network problem. The offline teacher is used instead.")
            } finally {
                conn?.disconnect()
            }
        }

    private fun readCapped(input: InputStream): String {
        input.use { s ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_RESPONSE) throw IOException("Response too large")
            }
            return out.toString("UTF-8")
        }
    }
}
