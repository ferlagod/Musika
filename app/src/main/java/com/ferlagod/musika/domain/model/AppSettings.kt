package com.ferlagod.musika.domain.model

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Material You (Android 12+). Por defecto, la paleta del logo. */
    val dynamicColor: Boolean = false,
    /** Carpeta concedida con el selector del sistema (SAF) para leer archivos `.lrc`. */
    val lyricsTreeUri: String? = null,
    /** Clave personal de la API de Last.fm. Sin ella, «Descubrir» usa MusicBrainz + ListenBrainz. */
    val lastFmApiKey: String? = null,
    /** El usuario ya leyó el aviso de que las descargas son solo para uso personal. */
    val downloadNoticeAccepted: Boolean = false,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }
