package com.zaroslikov.todo.ui.theme

import androidx.compose.ui.graphics.Color
import com.zaroslikov.desing.theme.blue_4
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.orang_9
import com.zaroslikov.desing.theme.purple
import com.zaroslikov.desing.theme.red_7

/**
 * Цвета списков, статусов и тегов. В БД хранится только индекс (`color_index`), поэтому
 * порядок менять нельзя — только дописывать в конец. Дефолтные статусы: 1, 3, 2.
 */
val todoColorPalette = listOf(
    gray_7,
    blue_4,
    green_shamrock,
    orang_9,
    red_7,
    purple,
    Color(0xFF0891B2),
    Color(0xFFDB2777)
)

/** Цвет по индексу из БД; индекс вне палитры (бэкап из новой версии) не роняет экран. */
fun todoColor(index: Int): Color = todoColorPalette[Math.floorMod(index, todoColorPalette.size)]

// Системные цвета iOS — главный экран и умные списки в стиле «Напоминаний»

/** Фон grouped-экранов iOS (systemGroupedBackground). */
val ios_grouped_bg = Color(0xFFF2F2F7)
val ios_blue = Color(0xFF007AFF)
val ios_red = Color(0xFFFF3B30)
val ios_gray = Color(0xFF8E8E93)
val ios_dark_gray = Color(0xFF5B5B60)
/** Плашка поиска (tertiarySystemFill). */
val ios_search_fill = Color(0xFFE3E3E8)
val ios_separator = Color(0xFFD1D1D6)
