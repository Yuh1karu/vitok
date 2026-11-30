package com.yuneko.app

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

const val ACCENT_DEFAULT = 0xFFBFF36AL

/** Цвета акцента, доступные всем. */
val FREE_ACCENTS = listOf(
    "Лайм" to ACCENT_DEFAULT,
    "Мята" to 0xFF4FE3B5L,
    "Небо" to 0xFF6CB6FFL,
    "Персик" to 0xFFFFA97AL,
)

/** Цвета акцента только для премиума. Кроме них премиум может ввести свой цвет. */
val PREM_ACCENTS = listOf(
    "Сирень" to 0xFFC49BFFL,
    "Роза" to 0xFFFF8FB0L,
    "Золото" to 0xFFFFC83DL,
    "Бирюза" to 0xFF2ED3D3L,
    "Коралл" to 0xFFFF6B6BL,
    "Лаванда" to 0xFF9DA8FFL,
)

/** Шрифты интерфейса: обычный бесплатно, остальные только для премиума. */
val FONT_CHOICES = listOf(
    "" to "Обычный",
    "serif" to "С засечками",
    "mono" to "Моноширинный",
    "cursive" to "Рукописный",
)

fun schemeOf(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else Color(0xFF0D1412)
    val surf = if (amoled) Color(0xFF0E0E0E) else Color(0xFF16201D)
    return darkColorScheme(
        primary = accent, onPrimary = bg,
        secondary = Color(0xFF4FE3B5), onSecondary = bg,
        background = bg, onBackground = Color(0xFFE8F0EA),
        surface = surf, onSurface = Color(0xFFE8F0EA),
        surfaceVariant = if (amoled) Color(0xFF181818) else Color(0xFF1F2B27),
        onSurfaceVariant = Color(0xFFA9B8B0),
    )
}
