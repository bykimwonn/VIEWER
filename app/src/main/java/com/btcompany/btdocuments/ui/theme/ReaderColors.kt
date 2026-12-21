package com.btcompany.btdocuments.ui.theme

import androidx.compose.ui.graphics.Color

// ── App brand ────────────────────────────────────────────────────────────────
val BtNavy = Color(0xFF0F2A47)
val BtBlue = Color(0xFF2563EB)
val BtBlueDark = Color(0xFF6EA8FE)

// ── Reader themes (Day / Sepia / Dark / AMOLED) ──────────────────────────────
data class ReaderColors(
    val background: Color,
    val surface: Color,
    val text: Color,
    val secondaryText: Color,
    val accent: Color,
    val divider: Color,
    val isDark: Boolean,
)

fun readerColors(theme: com.btcompany.btdocuments.data.settings.ReaderTheme): ReaderColors =
    when (theme) {
        com.btcompany.btdocuments.data.settings.ReaderTheme.DAY -> ReaderColors(
            background = Color(0xFFFFFFFF),
            surface = Color(0xFFF3F4F6),
            text = Color(0xFF1A1A1A),
            secondaryText = Color(0xFF5F6368),
            accent = Color(0xFF2563EB),
            divider = Color(0xFFE5E7EB),
            isDark = false,
        )

        com.btcompany.btdocuments.data.settings.ReaderTheme.SEPAIA -> ReaderColors(
            background = Color(0xFFF4ECD8),
            surface = Color(0xFFEADFC4),
            text = Color(0xFF4A3B2A),
            secondaryText = Color(0xFF7E6A52),
            accent = Color(0xFF9A6A33),
            divider = Color(0xFFE0D3B8),
            isDark = false,
        )

        com.btcompany.btdocuments.data.settings.ReaderTheme.DARK -> ReaderColors(
            background = Color(0xFF1E1E1E),
            surface = Color(0xFF2A2A2A),
            text = Color(0xFFE8E8E8),
            secondaryText = Color(0xFF9E9E9E),
            accent = Color(0xFF6EA8FE),
            divider = Color(0xFF343434),
            isDark = true,
        )

        com.btcompany.btdocuments.data.settings.ReaderTheme.AMOLED -> ReaderColors(
            background = Color(0xFF000000),
            surface = Color(0xFF121212),
            text = Color(0xFFE6E6E6),
            secondaryText = Color(0xFF8C8C8C),
            accent = Color(0xFF4C8DFF),
            divider = Color(0xFF1C1C1C),
            isDark = true,
        )
    }
