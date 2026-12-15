package com.ferlagod.musika.data.local.file

import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.id3.valuepair.TextEncoding
import java.util.logging.Level
import java.util.logging.Logger

/** Configuración global de JAudioTagger; se aplica una sola vez antes del primer uso. */
object JAudioTaggerSetup {
    private val done by lazy {
        // JAudioTagger registra muchísimo con java.util.logging
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
        TagOptionSingleton.getInstance().apply {
            // UTF-16 en ID3v2.3: acentos, eñes y alfabetos no latinos sin sorpresas
            setId3v23DefaultTextEncoding(TextEncoding.UTF_16)
            setId3v24DefaultTextEncoding(TextEncoding.UTF_8)
            isPadNumbers = false
            // Géneros como texto («Heavy Metal»), no como código ID3v1 «(137)»: iTunes no entiende
            // los códigos de la ampliación de Winamp y JAudioTagger tampoco los traduce al leerlos
            isWriteMp3GenresAsText = true
        }
        true
    }

    fun extensionOf(fileName: String): String = fileName.substringAfterLast('.', "").lowercase()

    fun ensure() {
        done
    }
}
