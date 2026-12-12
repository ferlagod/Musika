package com.ferlagod.musika.data.remote

import com.ferlagod.musika.domain.model.TagField
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicBrainzMappingTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private val response = """
        {"recordings": [{
          "id": "rec-1", "score": 100, "title": "So Payaso", "length": 263000,
          "artist-credit": [{"name": "Extremoduro", "joinphrase": ""}],
          "first-release-date": "1996",
          "tags": [{"name": "rock", "count": 3}, {"name": "spanish rock", "count": 1}],
          "releases": [
            {"id": "rel-comp", "title": "Grandes éxitos", "status": "Official", "date": "2004-10-01",
             "release-group": {"id": "rg-c", "primary-type": "Album", "secondary-types": ["Compilation"]},
             "media": [{"position": 1, "track": [{"number": "7", "position": 7}]}]},
            {"id": "rel-album", "title": "Agila", "status": "Official", "date": "1996-03-01",
             "release-group": {"id": "rg-a", "primary-type": "Album"},
             "media": [{"position": 1, "track": [{"number": "4", "position": 4}]}]}
          ]
        }]}
    """.trimIndent()

    @Test
    fun `propone primero el album oficial y rellena los campos`() {
        val recordings = json.decodeFromString(MbRecordingSearch.serializer(), response).recordings
        val list = MusicBrainzMapping.suggestions(recordings)
        assertEquals(listOf("Agila", "Grandes éxitos"), list.map { it.album })
        val first = list.first()
        assertEquals("rel-album", first.releaseId)
        assertEquals("rg-a", first.releaseGroupId)
        assertEquals("1996", first.year)
        assertEquals(4, first.trackNumber)
        assertNull(first.discNumber) // un solo disco: no se rellena
        assertEquals("Rock", first.genre)
        assertEquals("So Payaso", first.fields[TagField.TITLE])
        assertEquals("Extremoduro", first.fields[TagField.ALBUM_ARTIST])
    }

    @Test
    fun `consulta Lucene con comillas escapadas`() {
        assertEquals(
            "recording:\"Say \\\"Hi\\\"\" AND artist:\"AC/DC\"",
            MusicBrainzMapping.query("Say \"Hi\"", "AC/DC", null),
        )
        assertEquals("1996", MusicBrainzMapping.year("1996-03-01"))
        assertNull(MusicBrainzMapping.year("19"))
    }
}
