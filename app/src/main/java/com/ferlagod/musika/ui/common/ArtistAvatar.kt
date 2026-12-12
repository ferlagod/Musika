package com.ferlagod.musika.ui.common

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ferlagod.musika.data.repository.ArtistImageRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.math.abs

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ArtistImagesEntryPoint {
    fun artistImages(): ArtistImageRepository
}

private fun artistImages(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, ArtistImagesEntryPoint::class.java).artistImages()

/**
 * Foto circular del artista (de YouTube Music). Mientras carga, o si no hay foto, se ven sus
 * iniciales sobre un color estable derivado del nombre.
 */
@Composable
fun ArtistAvatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { artistImages(context) }
    val url by produceState(initialValue = repo.cached(name), name) { value = repo.imageFor(name) }
    Box(modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        Initials(name, size)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Foto del artista a sangre (cabecera de su pantalla). Sin foto, sus iniciales en grande sobre el
 * color estable de su nombre.
 */
@Composable
fun ArtistImage(name: String, modifier: Modifier = Modifier, initialsSize: Dp = 160.dp) {
    val context = LocalContext.current
    val repo = remember { artistImages(context) }
    val url by produceState(initialValue = repo.cached(name), name) { value = repo.imageFor(name) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Initials(name, initialsSize)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Initials(name: String, size: Dp) {
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
    )
    val (bg, fg) = palette[abs(name.lowercase().hashCode()) % palette.size]
    val initials = remember(name) {
        name.split(' ', '-', '&').filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    }
    Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.Center) {
        Text(initials, color = fg, style = TextStyle(fontSize = (size.value * 0.32f).sp, fontWeight = FontWeight.Bold))
    }
}
