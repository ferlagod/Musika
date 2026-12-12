package com.ferlagod.musika.domain.model

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Material You (Android 12+). Por defecto, la paleta del logo. */
    val dynamicColor: Boolean = false,
    /** En tema oscuro, fondo negro puro (#000000) para pantallas OLED. */
    val pureBlack: Boolean = false,
    /** El color de acento de toda la app sale de la carátula que suena. */
    val artworkAccent: Boolean = false,
    /** Carpeta concedida con el selector del sistema (SAF) para leer archivos `.lrc`. */
    val lyricsTreeUri: String? = null,
    /** Clave personal de la API de Last.fm. Sin ella, «Descubrir» usa MusicBrainz + ListenBrainz. */
    val lastFmApiKey: String? = null,
    /** El usuario ya leyó el aviso de que las descargas son solo para uso personal. */
    val downloadNoticeAccepted: Boolean = false,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }
