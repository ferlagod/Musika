package com.ferlagod.musika.data.download

import com.ferlagod.musika.data.remote.youtube.VideoTitles
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoTitlesTest {
    @Test
    fun splitsArtistAndTitleAndDropsVideoTags() {
        assertEquals("Rata Blanca" to "La Leyenda del Hada y el Mago", VideoTitles.split("Rata Blanca - La Leyenda del Hada y el Mago (Official Video)", "RataBlancaVEVO"))
    }

    @Test
    fun topicChannelGivesArtist() {
        assertEquals("Warcry" to "Alma de conquistador", VideoTitles.split("Alma de conquistador", "Warcry - Topic"))
    }

    @Test
    fun withoutSeparatorUsesUploader() {
        assertEquals("Dark Moor" to "The Chariot", VideoTitles.split("The Chariot [Lyric Video]", "Dark Moor"))
    }
}
