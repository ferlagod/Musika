package com.ferlagod.musika.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ferlagod.musika.MainActivity
import com.ferlagod.musika.R

/** Widget compacto 4×1: carátula, título/artista, anterior, reproducir/pausa y siguiente. */
class CompactPlayerWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                val snapshot = PlayerWidgetSync.read(currentState<Preferences>())
                CompactContent(snapshot)
            }
        }
    }
}

/**
 * Widget expandido 4×2: carátula grande, título/artista/cola activa, Me gusta, controles y acceso
 * directo al reproductor a pantalla completa.
 */
class ExpandedPlayerWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                val snapshot = PlayerWidgetSync.read(currentState<Preferences>())
                ExpandedContent(snapshot)
            }
        }
    }
}

class CompactPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CompactPlayerWidget()
}

class ExpandedPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExpandedPlayerWidget()
}

private fun openPlayerIntent(context: Context) = Intent(context, MainActivity::class.java)
    .setAction(MainActivity.ACTION_OPEN_PLAYER)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

private fun command(name: String) = actionRunCallback<PlayerWidgetAction>(actionParametersOf(PlayerWidgetAction.COMMAND to name))

@Composable
private fun CompactContent(s: WidgetSnapshot?) {
    val context = LocalContext.current
    val height = LocalSize.current.height
    val artSize = (height - 16.dp).coerceIn(40.dp, 64.dp)
    Row(
        GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(28.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(s, DpSize(artSize, artSize), GlanceModifier.clickable(actionStartActivity(openPlayerIntent(context))))
        Spacer(GlanceModifier.width(10.dp))
        Column(
            GlanceModifier.defaultWeight().clickable(actionStartActivity(openPlayerIntent(context))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TitleText(s, 14)
            SubtitleText(s?.takeIf { it.hasTrack }?.artist ?: context.getString(R.string.widget_idle_subtitle), 12)
        }
        ControlButton(R.drawable.widget_ic_previous, R.string.action_previous, PlayerWidgetAction.PREVIOUS)
        PlayButton(s?.isPlaying == true, 40)
        ControlButton(R.drawable.widget_ic_next, R.string.action_next, PlayerWidgetAction.NEXT)
    }
}

@Composable
private fun ExpandedContent(s: WidgetSnapshot?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val artSize = (size.height - 24.dp).coerceIn(72.dp, 160.dp).let { minOf(it, size.width * 0.42f) }
    Row(
        GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(28.dp)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(s, DpSize(artSize, artSize), GlanceModifier.clickable(actionStartActivity(openPlayerIntent(context))))
        Spacer(GlanceModifier.width(14.dp))
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s?.queueName?.uppercase() ?: context.getString(R.string.app_name).uppercase(),
                    style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                Image(
                    ImageProvider(R.drawable.widget_ic_open),
                    contentDescription = context.getString(R.string.widget_open_player),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(28.dp).padding(5.dp).cornerRadius(14.dp)
                        .clickable(actionStartActivity(openPlayerIntent(context))),
                )
            }
            Column(GlanceModifier.defaultWeight().fillMaxWidth().clickable(actionStartActivity(openPlayerIntent(context))), verticalAlignment = Alignment.CenterVertically) {
                TitleText(s, 16)
                SubtitleText(s?.takeIf { it.hasTrack }?.artist ?: context.getString(R.string.widget_idle_subtitle), 13)
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val liked = s?.liked == true
                Image(
                    ImageProvider(if (liked) R.drawable.widget_ic_favorite else R.drawable.widget_ic_favorite_border),
                    contentDescription = context.getString(if (liked) R.string.action_unlike else R.string.action_like),
                    colorFilter = ColorFilter.tint(if (liked) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(40.dp).padding(9.dp).cornerRadius(20.dp)
                        .then(if (s?.hasTrack == true) GlanceModifier.clickable(command(PlayerWidgetAction.LIKE)) else GlanceModifier),
                )
                Spacer(GlanceModifier.defaultWeight())
                ControlButton(R.drawable.widget_ic_previous, R.string.action_previous, PlayerWidgetAction.PREVIOUS)
                Spacer(GlanceModifier.width(4.dp))
                PlayButton(s?.isPlaying == true, 48)
                Spacer(GlanceModifier.width(4.dp))
                ControlButton(R.drawable.widget_ic_next, R.string.action_next, PlayerWidgetAction.NEXT)
            }
        }
    }
}

@Composable
private fun Artwork(s: WidgetSnapshot?, size: DpSize, modifier: GlanceModifier) {
    val context = LocalContext.current
    val px = (size.width.value * context.resources.displayMetrics.density).toInt().coerceIn(96, 360)
    val bitmap = remember(s?.artworkUri, px) { PlayerWidgetSync.loadArtwork(context, s?.artworkUri, px) }
    Box(
        modifier.size(size.width, size.height).cornerRadius(16.dp).background(GlanceTheme.colors.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(ImageProvider(bitmap), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize().cornerRadius(16.dp))
        } else {
            Image(
                ImageProvider(R.drawable.widget_ic_music), contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                modifier = GlanceModifier.size(size.width * 0.45f, size.height * 0.45f),
            )
        }
    }
}

@Composable
private fun TitleText(s: WidgetSnapshot?, sizeSp: Int) {
    val context = LocalContext.current
    Text(
        s?.takeIf { it.hasTrack }?.title ?: context.getString(R.string.widget_idle_title),
        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = sizeSp.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
}

@Composable
private fun SubtitleText(text: String, sizeSp: Int) {
    Spacer(GlanceModifier.height(2.dp))
    Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = sizeSp.sp), maxLines = 1)
}

@Composable
private fun ControlButton(icon: Int, label: Int, cmd: String) {
    val context = LocalContext.current
    Image(
        ImageProvider(icon),
        contentDescription = context.getString(label),
        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
        modifier = GlanceModifier.size(40.dp).padding(8.dp).cornerRadius(20.dp).clickable(command(cmd)),
    )
}

/** Reproducir/pausa destacado sobre un círculo del color principal (Material You). */
@Composable
private fun PlayButton(playing: Boolean, sizeDp: Int) {
    val context = LocalContext.current
    Box(
        GlanceModifier.size(sizeDp.dp).cornerRadius((sizeDp / 2).dp).background(GlanceTheme.colors.primary)
            .clickable(command(PlayerWidgetAction.TOGGLE)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(if (playing) R.drawable.widget_ic_pause else R.drawable.widget_ic_play),
            contentDescription = context.getString(if (playing) R.string.action_pause else R.string.action_play),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
            modifier = GlanceModifier.size((sizeDp * 0.55f).dp),
        )
    }
}
