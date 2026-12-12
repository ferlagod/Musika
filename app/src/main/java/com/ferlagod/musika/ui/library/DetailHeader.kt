package com.ferlagod.musika.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R

/** Alto de la barra superior bajo la de estado: la cabecera deja este hueco arriba. */
internal val DetailBarHeight = 64.dp

/**
 * Pantalla de detalle con cabecera inmersiva: la lista empieza bajo la barra de estado y la barra
 * superior es transparente hasta que la cabecera se pierde de vista; entonces se vuelve opaca y
 * muestra el título.
 *
 * @param collapseAfter cuánto hay que desplazar la cabecera para que la barra se vuelva opaca.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollapsingDetailScaffold(
    title: String,
    onBack: () -> Unit,
    listState: LazyListState,
    collapseAfter: Dp = 220.dp,
    actions: @Composable RowScope.() -> Unit = {},
    /** Sustituye a la barra superior (p. ej. por la barra del modo selección). */
    topBarOverride: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val thresholdPx = with(LocalDensity.current) { collapseAfter.toPx() }
    // derivedStateOf: solo recompone al cruzar el umbral, no en cada píxel de desplazamiento
    val solid by remember(listState, thresholdPx) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > thresholdPx }
    }
    val barColor by animateColorAsState(if (solid) MaterialTheme.colorScheme.surface else Color.Transparent, label = "barColor")
    val titleAlpha by animateFloatAsState(if (solid) 1f else 0f, label = "barTitle")

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp), content = content)
        if (topBarOverride != null) {
            topBarOverride()
            return@Box
        }
        TopAppBar(
            title = {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = titleAlpha })
            },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor),
        )
    }
}

/**
 * Cabecera con un degradado de [color] que se funde con el fondo. Deja hueco para la barra de estado
 * y la barra superior transparente.
 */
@Composable
fun GradientHeader(color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val background = MaterialTheme.colorScheme.background
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to color.copy(alpha = 0.75f), 0.55f to color.copy(alpha = 0.28f), 1f to background))
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = DetailBarHeight),
        content = content,
    )
}

/** Hueco del alto de la barra de estado (para cabeceras a sangre que no usan [GradientHeader]). */
@Composable
fun StatusBarSpacer() = Box(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))

/** Desplazamiento vertical de la primera fila, para el efecto de paralaje. */
fun LazyListState.headerScrollPx(): Float = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else 0f

internal val HeroHeight = 340.dp
