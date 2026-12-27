package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable

/**
 * What gets to the horizon falls into it: it slows down, narrows and goes out. It is the only bend of light in the lists, and it only moves layers that are
 * already drawn.
 */
fun Modifier.lens(list: LazyListState, key: Any): Modifier = graphicsLayer {
    val info = list.layoutInfo
    val i = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
    val above = -(i.offset + info.beforeContentPadding).toFloat() // how much of it has gone past the line, where the list begins
    if (above <= 0f || size.height <= 0f) return@graphicsLayer
    // only its last stretch: a tall one stays as it is while there is something to read in it
    val reach = size.height.coerceAtMost(110.dp.toPx())
    val t = (1 - (size.height - above) / reach).coerceIn(0f, 1f)
    if (t == 0f) return@graphicsLayer
    val s = 1 - 0.09f * t
    transformOrigin = TransformOrigin(0.5f, (above / size.height).coerceIn(0f, 1f))
    scaleX = s; scaleY = s
    alpha = 1 - 0.8f * t * t
    compositingStrategy = CompositingStrategy.ModulateAlpha // each thing fades by itself: no picture in between
}

/** The bar with the name of the page, over the horizon. */
@Composable
fun Bar(title: String, onBack: (() -> Unit)?, solid: Boolean, end: @Composable RowScope.() -> Unit = {}) {
    val h = LocalHorizon.current
    Row(
        Modifier.fillMaxWidth().then(if (solid) Modifier.background(Space.Abyss) else Modifier).height(h.line).padding(top = h.status).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconSpot(SpaceIcons.Back, "Volver", tag = "volver", onClick = onBack) else Spacer(Modifier.width(14.dp))
        LrText(title, Modifier.weight(1f).semantics { heading() }, style = Lr.type.headline, maxLines = 1)
        end()
    }
}

@Composable
fun IconSpot(icon: ImageVector, said: String, modifier: Modifier = Modifier, tag: String? = null, tint: Color = Space.Titanium, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(CircleShape).then(if (tag != null) Modifier.testTag(tag) else Modifier).touchable(onClick = onClick).semantics { contentDescription = said },
        contentAlignment = Alignment.Center,
    ) { LrIcon(icon, tint = tint, size = 23.dp) }
}

/** Something to do that is written. */
@Composable
fun WordButton(text: String, modifier: Modifier = Modifier, strong: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(if (!enabled) Space.Deep else if (strong) Space.Ultramarine else Space.MarineHigh.copy(alpha = 0.75f))
            .touchable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { LrText(text, style = Lr.type.label, color = if (enabled) Space.Ice else Space.Dim) }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = LrText(text, modifier.padding(start = 6.dp, top = 14.dp, bottom = 2.dp).semantics { heading() }, style = Lr.type.label, color = Space.Dim)

/** The list of a page: under the horizon, with room for the bar of gestures. */
@Composable
fun PageList(state: LazyListState = rememberLazyListState(), more: Dp = 24.dp, content: LazyListScope.() -> Unit) {
    val h = LocalHorizon.current
    LazyColumn(
        // the light goes out in the last stretch before the line, whatever it is that gets there
        Modifier.fillMaxSize().padding(top = h.line).drawWithCache {
            val deep = 26.dp.toPx()
            val dusk = Brush.verticalGradient(0f to Space.Abyss, 1f to Space.Abyss.copy(alpha = 0f), endY = deep)
            onDrawWithContent { drawContent(); if (state.canScrollBackward) drawRect(dusk, size = Size(size.width, deep)) }
        },
        state = state,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 18.dp, bottom = h.foot + more),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}
