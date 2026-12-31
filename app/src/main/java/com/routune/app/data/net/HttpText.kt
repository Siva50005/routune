package com.routune.app.data.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

/** Fetches one address. Separate from the services so that tests need no network. */
fun interface HttpText {
    /** @throws IOException when there is no answer, and [HttpStatusException] for an answer that says no. */
    fun get(url: String): String
}

class HttpStatusException(val code: Int) : IOException("HTTP $code")

class PlainHttpText @Inject constructor() : HttpText {
    override fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // Android's own name for itself would give away the phone's model.
            connection.setRequestProperty("User-Agent", "Routune")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw HttpStatusException(connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000
    }
}
