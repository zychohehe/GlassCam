package com.glasscam.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class GlassStyle { LIQUID, BLUR, OFF }

val ACCENTS = listOf(
    Color(0xFFFFE04A), // kuning (default)
    Color(0xFFFF4D4F), // merah
    Color(0xFF34C759), // hijau
    Color(0xFF2F7BFF), // biru
    Color(0xFFA855F7), // ungu
)

/** Pengaturan tampilan glass, disimpan di SharedPreferences. */
class GlassState(private val prefs: SharedPreferences) {
    var style by mutableStateOf(GlassStyle.values()[prefs.getInt("style", 0).coerceIn(0, 2)])
    var tint by mutableFloatStateOf(prefs.getFloat("tint", 0f))
    var accent by mutableIntStateOf(prefs.getInt("accent", 0).coerceIn(0, ACCENTS.lastIndex))
    var grid by mutableStateOf(prefs.getBoolean("grid", true))

    val accentColor: Color get() = ACCENTS[accent]

    fun save() {
        prefs.edit()
            .putInt("style", style.ordinal)
            .putFloat("tint", tint)
            .putInt("accent", accent)
            .putBoolean("grid", grid)
            .apply()
    }

    companion object {
        fun load(ctx: Context) =
            GlassState(ctx.getSharedPreferences("glasscam", Context.MODE_PRIVATE))
    }
}

/** Latar belakang kaca: gradien putih tipis, tint gelap (kejernihan), kilap atas, dan tepi spekular. */
fun Modifier.glassBackground(g: GlassState, shape: Shape): Modifier {
    val t = g.tint
    return when (g.style) {
        GlassStyle.OFF -> this.clip(shape).background(Color(0xE60B0B10))

        GlassStyle.BLUR -> this
            .clip(shape)
            .background(Color(0xFF1A1B22).copy(alpha = 0.55f + 0.40f * t))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), shape)

        GlassStyle.LIQUID -> this
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.20f),
                        Color.White.copy(alpha = 0.04f),
                        Color.White.copy(alpha = 0.12f),
                    )
                )
            )
            .background(Color(0xFF0A0B10).copy(alpha = 0.08f + 0.62f * t))
            .drawBehind {
                // kilap di bagian atas
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.45f,
                    )
                )
                // pantulan cahaya di sudut kiri atas
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width * 0.12f, 0f),
                        radius = size.width * 0.55f,
                    )
                )
            }
            .border(
                BorderStroke(
                    1.2.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.45f),
                        )
                    )
                ),
                shape,
            )
    }
}

@Composable
fun GlassSurface(
    glass: GlassState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glassBackground(glass, shape), content = content)
}

/** Klik tanpa ripple. */
@Composable
fun Modifier.tap(onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    size: TextUnit = 13.sp,
    spacing: TextUnit = 0.sp,
    bold: Boolean = true,
) {
    Text(
        text,
        modifier = modifier,
        color = color,
        fontSize = size,
        letterSpacing = spacing,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    )
}

@Composable
fun GlassCircle(
    glass: GlassState,
    glyph: String,
    modifier: Modifier = Modifier,
    diameter: Int = 48,
    onClick: () -> Unit,
) {
    GlassSurface(glass, modifier.size(diameter.dp).tap(onClick), CircleShape) {
        Box(Modifier.align(Alignment.Center)) { Label(glyph, size = 20.sp) }
    }
}
