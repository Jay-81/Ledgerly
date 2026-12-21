package com.ledgerly.android.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ============================================================================
// Warm Khata — Light Theme Tokens
// Warm, daylight-readable merchant notebook surfaces (never harsh sterile gray)
// ============================================================================
val LightPrimary = Color(0xFF164E63)          // Deep Indigo-Teal (Khata Ink)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFD6F0F5)
val LightOnPrimaryContainer = Color(0xFF082F3C)

val LightSecondary = Color(0xFFB45309)        // Warm Saffron-Amber Accent
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFFEF3C7)
val LightOnSecondaryContainer = Color(0xFF451A03)

val LightBackground = Color(0xFFFAF8F5)       // Warm off-white paper
val LightOnBackground = Color(0xFF1B1D1F)
val LightSurface = Color(0xFFFFFFFF)
val LightOnSurface = Color(0xFF1B1D1F)
val LightSurfaceVariant = Color(0xFFF2EFE9)   // Recessed warm paper
val LightOnSurfaceVariant = Color(0xFF4D5158)
val LightOutline = Color(0xFF78736A)
val LightOutlineVariant = Color(0xFFDED9CE)

// ============================================================================
// Warm Khata — Dark Theme Tokens
// Sophisticated charcoal/graphite surfaces with muted teal & warm amber accents
// ============================================================================
val DarkPrimary = Color(0xFF67C5D8)           // Muted Teal
val DarkOnPrimary = Color(0xFF042630)
val DarkPrimaryContainer = Color(0xFF113E4D)
val DarkOnPrimaryContainer = Color(0xFFC5EEF7)

val DarkSecondary = Color(0xFFF5B041)         // Muted Warm Amber
val DarkOnSecondary = Color(0xFF331D00)
val DarkSecondaryContainer = Color(0xFF4A310B)
val DarkOnSecondaryContainer = Color(0xFFFDE6B8)

val DarkBackground = Color(0xFF121417)        // Deep Charcoal
val DarkOnBackground = Color(0xFFECEAE4)
val DarkSurface = Color(0xFF1B1E23)           // Elevated Graphite
val DarkOnSurface = Color(0xFFECEAE4)
val DarkSurfaceVariant = Color(0xFF252930)    // Recessed Graphite
val DarkOnSurfaceVariant = Color(0xFFB8B4AC)
val DarkOutline = Color(0xFF8C8880)
val DarkOutlineVariant = Color(0xFF353A44)

// ============================================================================
// Legacy Aliases (kept for backwards compatibility during incremental refactor)
// ============================================================================
val IncomeGreen = Color(0xFF0B6E4F)
val IncomeGreenContainer = Color(0xFFDCF5EA)
val OnIncomeGreenContainer = Color(0xFF053827)
val OnIncomeGreen = Color(0xFFFFFFFF)

val ExpenseRed = Color(0xFFB91C1C)
val ExpenseRedContainer = Color(0xFFFDE8E8)
val OnExpenseRedContainer = Color(0xFF5B0B0B)
val OnExpenseRed = Color(0xFFFFFFFF)

val PrimaryBlue = LightPrimary

// ============================================================================
// Extended Semantic Colors (Fully Designed for Light & Dark)
// ============================================================================
@Immutable
data class LedgerlyExtendedColors(
    val income: Color,
    val onIncome: Color,
    val incomeContainer: Color,
    val onIncomeContainer: Color,
    val expense: Color,
    val onExpense: Color,
    val expenseContainer: Color,
    val onExpenseContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
    val neutralBadgeBg: Color,
    val neutralBadgeFg: Color,
    val heroCardBg: Color,
    val heroCardFg: Color,
    val heroCardSubtleFg: Color
)

val LightExtendedColors = LedgerlyExtendedColors(
    income = Color(0xFF0B6E4F),
    onIncome = Color(0xFFFFFFFF),
    incomeContainer = Color(0xFFDCF5EA),
    onIncomeContainer = Color(0xFF053827),
    expense = Color(0xFFB91C1C),
    onExpense = Color(0xFFFFFFFF),
    expenseContainer = Color(0xFFFDE8E8),
    onExpenseContainer = Color(0xFF5B0B0B),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF5C2D04),
    warningBorder = Color(0xFFD97706),
    neutralBadgeBg = Color(0xFFECE8DF),
    neutralBadgeFg = Color(0xFF44474F),
    heroCardBg = Color(0xFFFFFFFF),
    heroCardFg = Color(0xFF1B1D1F),
    heroCardSubtleFg = Color(0xFF4D5158)
)

val DarkExtendedColors = LedgerlyExtendedColors(
    income = Color(0xFF4AD295),
    onIncome = Color(0xFF003823),
    incomeContainer = Color(0xFF113829),
    onIncomeContainer = Color(0xFFB3F0D2),
    expense = Color(0xFFF28B82),
    onExpense = Color(0xFF5B0B0B),
    expenseContainer = Color(0xFF3E1818),
    onExpenseContainer = Color(0xFFFAD2CF),
    warning = Color(0xFFF5B041),
    warningContainer = Color(0xFF3A2A12),
    onWarningContainer = Color(0xFFFDE6B8),
    warningBorder = Color(0xFFD98A1A),
    neutralBadgeBg = Color(0xFF2B3038),
    neutralBadgeFg = Color(0xFFC8C4BC),
    heroCardBg = Color(0xFF1B1E23),
    heroCardFg = Color(0xFFECEAE4),
    heroCardSubtleFg = Color(0xFFB8B4AC)
)

val LocalLedgerlyColors = staticCompositionLocalOf { LightExtendedColors }
