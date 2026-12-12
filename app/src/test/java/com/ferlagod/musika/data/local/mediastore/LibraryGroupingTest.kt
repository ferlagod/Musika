package com.ferlagod.musika.data.local.mediastore

import com.ferlagod.musika.domain.model.LocalTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryGroupingTest {

    private fun track(
        id: Long,
        path: String,
        artist: String = "A",
        album: String = "X",
        albumId: Long = 1,
        genre: String? = null,
        volume: String = "external_primary",
        trackNo: Int? = null,
        disc: Int? = null,
        albumArtist: String? = null,
    ) = LocalTrack(
        id = id, contentUri = "content://x/$id", title = "T$id", artist = artist, album = album,
        albumArtist = albumArtist, albumId = albumId, artistId = artist.hashCode().toLong(), genre = genre,
        trackNumber = trackNo, discNumber = disc, year = null, durationMs = 1000, sizeBytes = 1,
        mimeType = "audio/mpeg", displayName = "t$id.mp3", relativePath = path, volumeName = volume,
        dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )

    @Test
    fun `folder tree keeps real hierarchy and counts`() {
        val tracks = listOf(
            track(1, "Music/Rock/"),
            track(2, "Music/Rock/"),
            track(3, "Music/Rock/80s/"),
            track(4, "Music/"),
            track(5, "Download/"),
            track(6, "Music/", volume = "1234-abcd"),
        )
        val roots = LibraryGrouping.folderTree(tracks) { if (it == "external_primary") "Interno" else "SD" }

        assertEquals(listOf("Interno", "SD"), roots.map { it.name })
        val internal = roots[0]
        assertEquals(5, internal.totalTrackCount)
        assertEquals(listOf("Download", "Music"), internal.subfolders.map { it.name })
        val music = internal.subfolders[1]
        assertEquals(1, music.trackCount)
        assertEquals(4, music.totalTrackCount)
        val rock = music.subfolders.single()
        assertEquals("Music/Rock", rock.path)
        assertEquals(2, rock.trackCount)
        assertEquals("Music/Rock/80s", rock.subfolders.single().path)
    }

    @Test
    fun `genres split multi-value tags case-insensitively`() {
        val genres = LibraryGrouping.genres(
            listOf(track(1, "M/", genre = "Rock; Pop"), track(2, "M/", genre = "rock"), track(3, "M/", genre = null)),
        )
        assertEquals(listOf("Pop" to 1, "Rock" to 2), genres.map { it.name to it.trackCount })
    }

    @Test
    fun `albums group by name and album artist, not MediaStore id`() {
        val tracks = listOf(
            // Mismo álbum repartido en dos carpetas: MediaStore le da dos ALBUM_ID
            track(1, "M/CD1/", artist = "Feat 1", albumArtist = "Main", albumId = 7),
            track(2, "M/CD2/", artist = "Feat 2", albumArtist = "main", albumId = 9),
            track(3, "M/", artist = "feat 1", albumId = 8, album = "Y"),
            // Mismo nombre de álbum, otro artista: es otro álbum
            track(4, "M/", artist = "Other", albumId = 7),
        )
        val albums = LibraryGrouping.albums(tracks)
        assertEquals(3, albums.size)
        val album = albums.first { it.id == tracks[0].albumKey }
        assertEquals("Main", album.artist)
        assertEquals(2, album.trackCount)
        val feat1 = LibraryGrouping.artists(tracks).first { it.name.equals("feat 1", true) }
        assertEquals(2, feat1.trackCount)
        assertEquals(2, feat1.albumCount)
    }

    @Test
    fun `collaborations neither split albums nor create combined artists`() {
        val tracks = listOf(
            track(1, "M/", artist = "No Doubt", album = "Rock Steady"),
            track(2, "M/", artist = "No Doubt/Lady Saw", album = "Rock Steady"),
            track(3, "M/", artist = "Shaggy feat. No Doubt", album = "Otro"),
            track(4, "M/", artist = "AC/DC", album = "Back In Black"),
        )
        assertEquals(3, LibraryGrouping.albums(tracks).size)
        val names = LibraryGrouping.artists(tracks).map { it.name }
        assertEquals(listOf("AC/DC", "Lady Saw", "No Doubt", "Shaggy"), names)
        assertEquals(listOf(1L, 2L, 3L), LibraryGrouping.tracksOfArtist(tracks, "no doubt").map { it.id }.sorted())
    }

    @Test
    fun `album order is disc then track number`() {
        val sorted = listOf(
            track(1, "M/", trackNo = 2, disc = 1), track(2, "M/", trackNo = 1, disc = 2), track(3, "M/", trackNo = 1, disc = 1),
        ).sortedWith(LibraryGrouping.albumTrackOrder)
        assertEquals(listOf(3L, 1L, 2L), sorted.map { it.id })
    }

    @Test
    fun `absolute paths map to volume and relative path`() {
        assertEquals("external_primary" to "Music/Rock/", MediaPaths.fromAbsolutePath("/storage/emulated/0/Music/Rock/a.mp3"))
        assertEquals("1234-abcd" to "Music/", MediaPaths.fromAbsolutePath("/storage/1234-ABCD/Music/a.mp3"))
    }
}
