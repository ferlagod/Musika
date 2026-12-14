package com.ferlagod.musika.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.artwork.ArtworkPalette
import com.ferlagod.musika.ui.artwork.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Genera una tarjeta visual estilizada (1080×1350) con la carátula, el degradado de su paleta y
 * los versos elegidos (o la portada destacada si se comparte la canción) y abre el selector del
 * sistema para enviarla a WhatsApp, Instagram, etc.
 */
object ShareCard {

    suspend fun share(
        context: Context,
        title: String,
        artist: String,
        artworkUri: String?,
        palette: ArtworkPalette,
        lines: List<String> = emptyList(),
    ) {
        val file = withContext(Dispatchers.IO) {
            val cover = artworkUri?.let { loadBitmap(context, it) }
            val card = render(context, title, artist, cover, palette, lines)
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val out = File(dir, "musika_share.png")
            FileOutputStream(out).use { card.compress(Bitmap.CompressFormat.PNG, 95, it) }
            card.recycle()
            out
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "$title — $artist")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share_card)))
    }

    private suspend fun loadBitmap(context: Context, uri: String): Bitmap? = runCatching {
        val req = ImageRequest.Builder(context)
            .data(TrackArtwork(uri))
            .size(720)
            .allowHardware(false)
            .build()
        (context.imageLoader.execute(req) as? SuccessResult)?.image?.toBitmap()
    }.getOrNull()

    private fun render(
        context: Context,
        title: String,
        artist: String,
        cover: Bitmap?,
        palette: ArtworkPalette,
        lines: List<String>,
    ): Bitmap {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(palette.primary.toArgb(), palette.secondary.toArgb(), 0xFF0A0A0C.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Halo suave del acento para dar profundidad
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val accent = palette.accent.toArgb()
            val transparent = accent and 0x00FFFFFF
            val soft = (0x55 shl 24) or transparent
            shader = RadialGradient(w * 0.2f, h * 0.18f, w * 0.85f, soft, transparent, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)

        // Velo oscuro sutil para asegurar lectura impecable en blanco
        val veilPaint = Paint().apply { color = 0x38000000 }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), veilPaint)

        val font = runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull() ?: Typeface.DEFAULT
        val bold = Typeface.create(font, Typeface.BOLD)
        val pad = 84f

        if (lines.isNotEmpty()) {
            // Cabecera compacta: carátula + título + artista
            val artSize = 148f
            val artRect = RectF(pad, pad, pad + artSize, pad + artSize)
            drawRoundedArtwork(c, cover, artRect, 26f)

            val textLeft = pad + artSize + 36f
            val textWidth = (w - pad - textLeft).toInt().coerceAtLeast(200)
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 44f
                typeface = bold
            }
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCCFFFFFF.toInt()
                textSize = 34f
                typeface = font
            }
            val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, textWidth)
                .setMaxLines(2).build()
            c.save()
            c.translate(textLeft, pad + 12f)
            titleLayout.draw(c)
            c.translate(0f, titleLayout.height + 10f)
            val artistLayout = StaticLayout.Builder.obtain(artist, 0, artist.length, artistPaint, textWidth)
                .setMaxLines(1).build()
            artistLayout.draw(c)
            c.restore()

            // Versos grandes centrados verticalmente
            val quoteText = lines.joinToString("\n")
            val quoteSize = when {
                quoteText.length > 180 -> 48f
                quoteText.length > 110 -> 58f
                else -> 68f
            }
            val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = quoteSize
                typeface = bold
            }
            val quoteLayout = StaticLayout.Builder.obtain(quoteText, 0, quoteText.length, quotePaint, (w - pad * 2).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(14f, 1.05f)
                .build()
            val availTop = pad + artSize + 64f
            val availBottom = h - 160f
            val quoteY = (availTop + ((availBottom - availTop - quoteLayout.height) / 2f).coerceAtLeast(0f))
            c.save()
            c.translate(pad, quoteY)
            quoteLayout.draw(c)
            c.restore()
        } else {
            // Tarjeta de canción: carátula grande centrada + título y artista debajo
            val artSize = 760f
            val artLeft = (w - artSize) / 2f
            val artTop = 140f
            drawRoundedArtwork(c, cover, RectF(artLeft, artTop, artLeft + artSize, artTop + artSize), 44f)

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 58f
                typeface = bold
            }
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCCFFFFFF.toInt()
                textSize = 40f
                typeface = font
            }
            val textWidth = (w - pad * 2).toInt()
            val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(2).build()
            val artistLayout = StaticLayout.Builder.obtain(artist, 0, artist.length, artistPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(1).build()
            c.save()
            c.translate(pad, artTop + artSize + 64f)
            titleLayout.draw(c)
            c.translate(0f, titleLayout.height + 16f)
            artistLayout.draw(c)
            c.restore()
        }

        // Pie discreto con la marca
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            textSize = 32f
            typeface = bold
            letterSpacing = 0.08f
        }
        c.drawText("MUSIKA", pad, h - 76f, brandPaint)
        return bmp
    }

    private fun drawRoundedArtwork(canvas: Canvas, cover: Bitmap?, rect: RectF, radius: Float) {
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x55000000
            setShadowLayer(36f, 0f, 16f, 0x77000000)
        }
        canvas.drawRoundRect(rect, radius, radius, shadow)
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        if (cover != null) {
            val side = minOf(cover.width, cover.height)
            val src = Rect((cover.width - side) / 2, (cover.height - side) / 2, (cover.width + side) / 2, (cover.height + side) / 2)
            canvas.drawBitmap(cover, src, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRect(rect, Paint().apply { color = 0x33FFFFFF })
        }
        canvas.restore()
    }
}
