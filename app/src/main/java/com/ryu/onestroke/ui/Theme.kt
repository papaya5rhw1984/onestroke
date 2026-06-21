package com.ryu.onestroke.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 한붓그리기 브랜드 색 */
object Brand {
    val Accent = Color(0xFF4DB6AC)   // teal
    val Ink = Color(0xFF12303A)
}

private val Dark = darkColorScheme(
    primary = Brand.Accent,
    background = Color(0xFF0E1B22),
    surface = Color(0xFF16262E)
)
private val Light = lightColorScheme(
    primary = Brand.Accent,
    background = Color(0xFFF2F7F6),
    surface = Color(0xFFFFFFFF)
)

@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, content = content)
}
