package com.ferlagod.musika.data.remote

import okhttp3.Interceptor
import okhttp3.Response

/**
 * MusicBrainz admite como mucho una petición por segundo por cliente y responde 503 si se supera.
 * Este interceptor separa todas las peticiones de la app a musicbrainz.org (vengan de donde
 * vengan: completado de etiquetas, editor, Descubrir...) y, si aun así llega un 503, espera lo que
 * pida el servidor y lo vuelve a intentar.
 */
class MusicBrainzRateLimiter(
    private val minIntervalMs: Long = 1_100,
    private val maxRetries: Int = 3,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = System::currentTimeMillis,
) : Interceptor {
    private val lock = Any()
    private var lastRequestAt = 0L

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.host.endsWith(HOST)) return chain.proceed(request)
        var attempt = 0
        while (true) {
            waitTurn()
            val response = chain.proceed(request)
            if (response.code != 503 || attempt >= maxRetries) return response
            val retryAfter = response.header("Retry-After")?.trim()?.toLongOrNull()?.times(1000)
            response.close()
            attempt++
            sleep((retryAfter ?: (2_000L * attempt)).coerceIn(1_000, 30_000))
        }
    }

    /** Bloquea hasta que ha pasado el intervalo mínimo desde la anterior petición. */
    private fun waitTurn() = synchronized(lock) {
        val wait = lastRequestAt + minIntervalMs - now()
        if (wait > 0) sleep(wait)
        lastRequestAt = now()
    }

    private companion object {
        const val HOST = "musicbrainz.org"
    }
}
