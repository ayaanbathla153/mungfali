package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =============================================================================
// Traditional, High-Contrast Khata Accounting Palette
// All text/surface pairs meet WCAG AA/AAA readability in both Light & Dark.
// Colors are intentionally internal to ui.theme so screens MUST use
// MaterialTheme.colorScheme or KhataTheme.colors (zero hardcoded light hexes).
// =============================================================================

// --- LIGHT MODE (DEFAULT) — Clean Paper Ledger ---
internal val LightBackground = Color(0xFFF7F6F2)       // Warm off-white paper
internal val LightSurface = Color(0xFFFFFFFF)          // Crisp pure white cards/inputs
internal val LightSurfaceVariant = Color(0xFFEEECE5)   // Soft neutral stone for subtle containers
internal val LightOnSurface = Color(0xFF141614)        // Deep charcoal black (>16:1 on white)
internal val LightOnSurfaceVariant = Color(0xFF454A45) // Clearly visible secondary text (>8.5:1 on white)
internal val LightDisabledText = Color(0xFF6B706B)     // Legible muted text (>4.8:1 on white)
internal val LightOutline = Color(0xFFCBC6BC)          // Crisp subtle card & input borders
internal val LightOutlineVariant = Color(0xFFE3DFD6)   // Subtle divider hairlines

internal val LightPrimary = Color(0xFF165B2D)          // Traditional deep ledger green
internal val LightOnPrimary = Color(0xFFFFFFFF)
internal val LightPrimaryContainer = Color(0xFFE5F3EA)
internal val LightOnPrimaryContainer = Color(0xFF0C3B1C)

internal val LightSecondary = Color(0xFF164E7A)        // Classic ink navy-blue
internal val LightOnSecondary = Color(0xFFFFFFFF)
internal val LightSecondaryContainer = Color(0xFFE6F0F8)
internal val LightOnSecondaryContainer = Color(0xFF0B2D4A)

internal val LightTertiary = Color(0xFF9A4C00)         // Restrained warm ochre
internal val LightOnTertiary = Color(0xFFFFFFFF)
internal val LightTertiaryContainer = Color(0xFFFFF3E4)
internal val LightOnTertiaryContainer = Color(0xFF5A2A00)

internal val LightError = Color(0xFFB91C1C)            // High-contrast crimson red (6.5:1 on white)
internal val LightOnError = Color(0xFFFFFFFF)
internal val LightErrorContainer = Color(0xFFFEF2F2)   // Clean unmistakable error banner bg
internal val LightOnErrorContainer = Color(0xFF7F1D1D) // Bold dark red text (9.6:1 on errorContainer)
internal val LightErrorBorder = Color(0xFFDC2626)      // Strong red outline for errors & invalid fields

// Light semantic tokens
internal val LightPositiveText = Color(0xFF14632B)     // 7.1:1 on white
internal val LightPositiveContainer = Color(0xFFE7F5EC)
internal val LightOnPositiveContainer = Color(0xFF0D461E)

internal val LightWarningText = Color(0xFF9A4800)      // 6.3:1 on white
internal val LightWarningContainer = Color(0xFFFFF7EB)
internal val LightOnWarningContainer = Color(0xFF6B3100)
internal val LightWarningBorder = Color(0xFFD97706)

internal val LightInfoText = Color(0xFF0E5685)         // 7.4:1 on white
internal val LightInfoContainer = Color(0xFFEDF5FC)
internal val LightOnInfoContainer = Color(0xFF0A3D61)

internal val LightSummaryCardBg = Color(0xFFF3F8F4)
internal val LightSummaryCardBorder = Color(0xFFB3D2BC)

// --- DARK MODE — High-Contrast Neutral Charcoal ---
internal val DarkBackground = Color(0xFF121417)        // Clean neutral dark charcoal
internal val DarkSurface = Color(0xFF1C2026)           // Distinct elevated cards/dialogs
internal val DarkSurfaceVariant = Color(0xFF262C34)    // Clearly distinguishable inputs/chips
internal val DarkOnSurface = Color(0xFFF2F4F7)         // Crisp near-white primary text (>14.5:1 on surface)
internal val DarkOnSurfaceVariant = Color(0xFFBDC4CF)  // High-readability secondary text (>9.2:1 on surface)
internal val DarkDisabledText = Color(0xFF8B94A3)      // Legible disabled text (>5.1:1 on surface)
internal val DarkOutline = Color(0xFF424A56)           // Visible card & field borders
internal val DarkOutlineVariant = Color(0xFF2E3540)    // Clean dark dividers

internal val DarkPrimary = Color(0xFF70E095)           // Bright legible mint green (>10:1 on dark surface)
internal val DarkOnPrimary = Color(0xFF062912)
internal val DarkPrimaryContainer = Color(0xFF173D25)
internal val DarkOnPrimaryContainer = Color(0xFFC8F7D7)

internal val DarkSecondary = Color(0xFF70BAFA)         // Crisp legible sky blue (>8.2:1 on dark surface)
internal val DarkOnSecondary = Color(0xFF062540)
internal val DarkSecondaryContainer = Color(0xFF153450)
internal val DarkOnSecondaryContainer = Color(0xFFCFE8FE)

internal val DarkTertiary = Color(0xFFFBC152)          // Warm legible gold-amber (>10.3:1 on dark surface)
internal val DarkOnTertiary = Color(0xFF382200)
internal val DarkTertiaryContainer = Color(0xFF452E0A)
internal val DarkOnTertiaryContainer = Color(0xFFFFE7B8)

internal val DarkError = Color(0xFFFF7D73)             // Bright readable coral red (>7.2:1 on dark surface)
internal val DarkOnError = Color(0xFF4A0708)
internal val DarkErrorContainer = Color(0xFF421419)    // Deep unmistakable crimson banner bg
internal val DarkOnErrorContainer = Color(0xFFFFDAD6)  // Crisp light pink-white text (>11.5:1 on container)
internal val DarkErrorBorder = Color(0xFFF87171)       // Bright red border for errors & invalid fields

// Dark semantic tokens
internal val DarkPositiveText = Color(0xFF70E095)      // 10.2:1 on dark surface
internal val DarkPositiveContainer = Color(0xFF153622)
internal val DarkOnPositiveContainer = Color(0xFFC8F7D7)

internal val DarkWarningText = Color(0xFFFBC152)       // 10.3:1 on dark surface
internal val DarkWarningContainer = Color(0xFF3E290A)
internal val DarkOnWarningContainer = Color(0xFFFFE7B8)
internal val DarkWarningBorder = Color(0xFFF59E0B)

internal val DarkInfoText = Color(0xFF70BAFA)          // 8.2:1 on dark surface
internal val DarkInfoContainer = Color(0xFF132F49)
internal val DarkOnInfoContainer = Color(0xFFCFE8FE)

internal val DarkSummaryCardBg = Color(0xFF19271F)
internal val DarkSummaryCardBorder = Color(0xFF2F593D)

// Restrained primary action button tones (guaranteed high-contrast labels in both modes)
internal val LightActionPurchaseBg = Color(0xFF165B2D)
internal val LightActionSaleBg = Color(0xFF9A4C00)
internal val LightActionPackingBg = Color(0xFF164E7A)
internal val LightActionPaymentBg = Color(0xFF2C4A52)

internal val DarkActionPurchaseBg = Color(0xFF1F6E39)
internal val DarkActionSaleBg = Color(0xFFB45B09)
internal val DarkActionPackingBg = Color(0xFF1C628F)
internal val DarkActionPaymentBg = Color(0xFF2B676B)

// Public backwards-compatible semantic aliases used by existing Android screens
val HarvestGreen = LightPrimary
val HarvestGreenDark = Color(0xFF0E4420)
val HarvestGreenLight = LightPrimaryContainer
val RoastedAmber = LightTertiary
val RoastedAmberLight = LightTertiaryContainer
val SlateTeal = LightSecondary
val SlateTealLight = LightSecondaryContainer
val TerracottaRed = LightError
val TerracottaRedLight = LightErrorContainer

