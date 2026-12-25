package dev.absolutelr.mc.core

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

class HttpException(val code: Int, val url: String, val body: String) : IOException("HTTP $code en $url")

/** The only door to the network. Tests replace it, so no unit test ever leaves the machine. */
interface Http {
    fun get(url: String, headers: Map<String, String> = emptyMap()): InputStream

    /** Answers the body even for 4xx: the sign-in protocol reports "still waiting" with a 400. */
    fun post(url: String, body: String, contentType: String, headers: Map<String, String> = emptyMap()): Reply

    data class Reply(val code: Int, val body: String)
}

fun Http.text(url: String, headers: Map<String, String> = emptyMap()): String =
    get(url, headers).use { it.readBytes().decodeToString() }

class UrlHttp(private val userAgent: String) : Http {
    override fun get(url: String, headers: Map<String, String>): InputStream {
        val c = open(url, headers)
        val code = c.responseCode
        if (code !in 200..299) {
            val body = c.errorStream?.use { it.readBytes().decodeToString().take(2000) }.orEmpty()
            c.disconnect()
            throw HttpException(code, url, body)
        }
        return c.inputStream
    }

    override fun post(url: String, body: String, contentType: String, headers: Map<String, String>): Http.Reply {
        val c = open(url, headers)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", contentType)
        c.outputStream.use { it.write(body.encodeToByteArray()) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        return Http.Reply(code, stream?.use { it.readBytes().decodeToString() }.orEmpty())
    }

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection {
        val uri = URI(url)
        // Everything downloaded ends up running on the phone: plain HTTP is never an option.
        if (uri.scheme != "https") throw IOException("Solo se permite https: $url")
        return (uri.toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", userAgent)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
    }
}
