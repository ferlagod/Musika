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
    /** Deslizar una canción a la derecha la pone a continuación; a la izquierda, al final de la cola. */
    val swipeToQueue: Boolean = true,
    /** Duración mínima para que un audio aparezca en la biblioteca (0 = todos). */
    val minTrackDurationSec: Int = 0,
    /** Carpetas ocultas de toda la biblioteca (claves de [FolderKey]). */
    val excludedFolders: Set<String> = emptySet(),
    val sort: LibrarySortSettings = LibrarySortSettings(),
    /** Qué hace el botón «No me gusta»: enviar el archivo a la papelera o solo quitarlo de la cola. */
    val dislikeAction: DislikeAction = DislikeAction.DELETE,
    /** Si está activo, la biblioteca solo lee la carpeta Music/ de cada volumen (evita audios de WhatsApp). */
    val onlyMusicFolder: Boolean = true,
    /**
     * Buscar en YouTube Music las fotos de los artistas de la biblioteca (envía sus nombres).
     * Activado por defecto; se puede apagar en Ajustes → Privacidad. «Descubrir» no depende de este ajuste (ya consulta esos servicios al abrirse).
     */
    val onlineArtistPhotos: Boolean = true,
) {
    val libraryFilter: LibraryFilter get() = LibraryFilter(minTrackDurationSec * 1000L, excludedFolders)
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class DislikeAction { DELETE, SKIP_ONLY }
