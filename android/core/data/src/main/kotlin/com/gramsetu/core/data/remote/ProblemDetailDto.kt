package com.gramsetu.core.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.net.SocketTimeoutException

@Serializable
data class ProblemDetailDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val instance: String? = null,
)

object ProblemDetailParser {
    fun formatNetworkError(throwable: Throwable): String {
        return when (throwable) {
            is SocketTimeoutException -> "Server timed out — check network and try again."
            else -> "Server unreachable — showing device data."
        }
    }

    fun parseMessage(
        json: Json,
        response: Response<*>,
    ): String {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull()?.trim()
        val parsed =
            if (!raw.isNullOrBlank()) {
                try {
                    json.decodeFromString<ProblemDetailDto>(raw)
                } catch (_: SerializationException) {
                    null
                }
            } else {
                null
            }
        return parsed?.detail?.takeIf { it.isNotBlank() }
            ?: parsed?.title?.takeIf { it.isNotBlank() }
            ?: "HTTP ${response.code()}"
    }
}
