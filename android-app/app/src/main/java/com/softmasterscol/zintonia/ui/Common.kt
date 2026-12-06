package com.softmasterscol.zintonia.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.softmasterscol.zintonia.data.Channel
import com.softmasterscol.zintonia.data.Text

/**
 * Elemento que se puede enfocar con el control y activar con OK.
 * Al enfocarse: anillo verde lima, color de fondo propio y (opcional) un poco más grande.
 */
@Composable
fun ZCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    bg: Color = Color.Transparent,
    bgFocused: Color = bg,
    scale: Float = 1f,
    ring: Boolean = true,
    onFocus: ((Boolean) -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val s by animateFloatAsState(if (focused) scale else 1f, tween(120), label = "s")
    Box(
        modifier
            .onFocusChanged { f -> onFocus?.invoke(f.isFocused) }
            .graphicsLayer { scaleX = s; scaleY = s }
            .clip(shape)
            .background(if (focused) bgFocused else bg, shape)
            .then(if (focused && ring) Modifier.border(3.dp, Z.Lime, shape) else Modifier)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) { content(focused) }
}

/** Botón redondeado (primario morado o normal). */
@Composable
fun ZButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    danger: Boolean = false,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    height: Dp = 52.dp
) {
    val bg = when {
        primary -> Z.Purple
        danger -> Z.Danger
        else -> Color(0xE62A2255)
    }
    ZCard(onClick, modifier.height(height), RoundedCornerShape(14.dp), bg, bg, scale = 1.04f) {
        Row(Modifier.align(Alignment.Center).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Ico(icon, Color.White, 20.dp); androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp)) }
            T(label, 19, color = Color.White, weight = FontWeight.SemiBold)
        }
    }
}

/** Logo del canal (tvg-logo) sobre fondo blanco; mientras carga o si no hay, las iniciales. */
@Composable
fun Logo(ch: Channel, size: Dp, radius: Dp = 10.dp, textSize: Int = 15) {
    var ok by remember(ch.logo) { mutableStateOf(false) }
    val shape = RoundedCornerShape(radius)
    Box(Modifier.size(size).clip(shape).background(if (ok) Color.White else Z.Surface3, shape), contentAlignment = Alignment.Center) {
        if (!ok) T(Text.initials(ch.name), textSize, color = Z.Soft, weight = FontWeight.Bold)
        if (ch.hasLogo) {
            AsyncImage(
                model = ch.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(size / 14),
                onState = { ok = it is AsyncImagePainter.State.Success }
            )
        }
    }
}

/** Etiqueta pequeña: EN VIVO, HD, grupo... */
@Composable
fun Chip(text: String, bg: Color = Color(0x24B9B2D9), color: Color = Color(0xFFE5E1F8), outline: Boolean = false) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.height(28.dp).widthIn(max = 260.dp).clip(shape)
            .then(if (outline) Modifier.border(1.dp, Color(0x38B9B2D9), shape) else Modifier.background(bg, shape))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { T(text, 13, color = color, weight = FontWeight.Bold) }
}

/** Tecla del control dibujada (para las ayudas de abajo). */
@Composable
fun KeyCap(text: String, yellow: Boolean = false) {
    if (yellow) {
        Box(Modifier.size(14.dp).clip(RoundedCornerShape(7.dp)).background(Z.Yellow))
        return
    }
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.height(24.dp).widthIn(min = 28.dp).clip(shape).background(Z.Surface2, shape)
            .border(1.dp, Color(0x2EB9B2D9), shape).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) { T(text, 12, color = Color.White, weight = FontWeight.Bold, align = TextAlign.Center) }
}

@Composable
fun Hints(vararg items: Pair<String, String>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        for ((key, label) in items) {
            KeyCap(key, yellow = key == "amarillo")
            androidx.compose.foundation.layout.Spacer(Modifier.size(7.dp))
            T(label, 14, color = Color(0xFFD6D0F0))
            androidx.compose.foundation.layout.Spacer(Modifier.size(20.dp))
        }
    }
}

/** Ruedita de "cargando" en verde lima. */
@Composable
fun Spinner(size: Dp = 44.dp, stroke: Dp = 5.dp) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "a")
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        val sz = Size(this.size.width - w, this.size.height - w)
        drawArc(Color(0x33FFFFFF), 0f, 360f, false, Offset(w / 2, w / 2), sz, style = Stroke(w))
        drawArc(Z.Lime, angle, 90f, false, Offset(w / 2, w / 2), sz, style = Stroke(w, cap = StrokeCap.Round))
    }
}
