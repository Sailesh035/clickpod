package com.example.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.ChassisFinish

data class LcdPalette(
    val bezel: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val headerTop: Color,
    val headerBottom: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val highlightTop: Color,
    val highlightBottom: Color,
    val onHighlight: Color,
    val lyricGlow: Color
)

data class ChassisPalette(
    val bodyTop: Color,
    val bodyBottom: Color,
    val bodyBorder: Color,
    val wheelSurface: Color,
    val wheelRim: Color,
    val wheelGlyph: Color,
    val centerTop: Color,
    val centerBottom: Color,
    val accent: Color,
    val swatchPreview: Color,
    val lcd: LcdPalette
)

private val DefaultDarkLcd = LcdPalette(
    bezel = Color(0xFF0A0C10),
    surface = Color(0xFF10141C),
    surfaceElevated = Color(0xFF171D28),
    headerTop = Color(0xFF212938),
    headerBottom = Color(0xFF141A24),
    divider = Color(0xFF263042),
    textPrimary = Color(0xFFF3F6FB),
    textSecondary = Color(0xFF9AA7BD),
    textMuted = Color(0xFF637087),
    highlightTop = Color(0xFF3E92FF),
    highlightBottom = Color(0xFF1D6CE0),
    onHighlight = Color(0xFFFFFFFF),
    lyricGlow = Color(0xFF54E89B)
)

private val ClassicLightLcd = LcdPalette(
    bezel = Color(0xFF1C2029),
    surface = Color(0xFFF5F8FC),
    surfaceElevated = Color(0xFFE7EEF7),
    headerTop = Color(0xFFDCE5F2),
    headerBottom = Color(0xFFC8D5E8),
    divider = Color(0xFFBAC8DC),
    textPrimary = Color(0xFF131B26),
    textSecondary = Color(0xFF47576E),
    textMuted = Color(0xFF74849C),
    highlightTop = Color(0xFF4295FF),
    highlightBottom = Color(0xFF1B69DC),
    onHighlight = Color(0xFFFFFFFF),
    lyricGlow = Color(0xFF0E8F4E)
)

private val RetroMono2001Lcd = LcdPalette(
    bezel = Color(0xFF242B27),
    surface = Color(0xFFC5D5C4),
    surfaceElevated = Color(0xFFB5C7B4),
    headerTop = Color(0xFFB2C5B1),
    headerBottom = Color(0xFFA1B6A0),
    divider = Color(0xFF839982),
    textPrimary = Color(0xFF182419),
    textSecondary = Color(0xFF314433),
    textMuted = Color(0xFF516653),
    highlightTop = Color(0xFF2A3D2C),
    highlightBottom = Color(0xFF182619),
    onHighlight = Color(0xFFD2E3D1),
    lyricGlow = Color(0xFF142416)
)

private val CrimsonNoirLcd = DefaultDarkLcd.copy(
    surface = Color(0xFF120E10),
    surfaceElevated = Color(0xFF1D1518),
    headerTop = Color(0xFF2B191E),
    headerBottom = Color(0xFF180F12),
    divider = Color(0xFF3B242B),
    highlightTop = Color(0xFFE63946),
    highlightBottom = Color(0xFFB31E2C),
    lyricGlow = Color(0xFFFF6B7A)
)

private val SunsetAmberLcd = DefaultDarkLcd.copy(
    surface = Color(0xFF15120E),
    surfaceElevated = Color(0xFF211B14),
    headerTop = Color(0xFF302418),
    headerBottom = Color(0xFF1C160F),
    divider = Color(0xFF423322),
    highlightTop = Color(0xFFFF922B),
    highlightBottom = Color(0xFFD96B0C),
    lyricGlow = Color(0xFFFFB84D)
)

private val CyberVioletLcd = DefaultDarkLcd.copy(
    surface = Color(0xFF0F0D18),
    surfaceElevated = Color(0xFF181428),
    headerTop = Color(0xFF241D3C),
    headerBottom = Color(0xFF141023),
    divider = Color(0xFF362C58),
    highlightTop = Color(0xFFA855F7),
    highlightBottom = Color(0xFF7C3AED),
    lyricGlow = Color(0xFF38BDF8)
)

val LocalLcdPalette = compositionLocalOf { DefaultDarkLcd }

object ClickPodColors {
    val LcdBezel = DefaultDarkLcd.bezel
    val LcdSurface = DefaultDarkLcd.surface
    val LcdSurfaceElevated = DefaultDarkLcd.surfaceElevated
    val LcdDivider = DefaultDarkLcd.divider
    val LcdTextPrimary = DefaultDarkLcd.textPrimary
    val LcdTextSecondary = DefaultDarkLcd.textSecondary
    val HighlightTop = DefaultDarkLcd.highlightTop
    val SpotifyEmerald = Color(0xFF1DB954)
    val WarningAmber = Color(0xFFF4B740)
    val ErrorRose = Color(0xFFFF6B7A)

    fun chassisFor(finish: ChassisFinish): ChassisPalette = when (finish) {
        ChassisFinish.SILVER -> ChassisPalette(
            bodyTop = Color(0xFFE7EBF0),
            bodyBottom = Color(0xFFC7CFD9),
            bodyBorder = Color(0xFFA9B2BE),
            wheelSurface = Color(0xFFF6F8FA),
            wheelRim = Color(0xFFB3BCC8),
            wheelGlyph = Color(0xFF5A6577),
            centerTop = Color(0xFFE1E6EC),
            centerBottom = Color(0xFFCDD5DF),
            accent = Color(0xFF1D6CE0),
            swatchPreview = Color(0xFFD2DAE3),
            lcd = DefaultDarkLcd
        )
        ChassisFinish.GRAPHITE -> ChassisPalette(
            bodyTop = Color(0xFF2B303A),
            bodyBottom = Color(0xFF191D24),
            bodyBorder = Color(0xFF3C4352),
            wheelSurface = Color(0xFF15181F),
            wheelRim = Color(0xFF363D4B),
            wheelGlyph = Color(0xFFB8C2D4),
            centerTop = Color(0xFF2E3440),
            centerBottom = Color(0xFF20252E),
            accent = Color(0xFF1DB954),
            swatchPreview = Color(0xFF2B303A),
            lcd = DefaultDarkLcd
        )
        ChassisFinish.CLASSIC_WHITE -> ChassisPalette(
            bodyTop = Color(0xFFFAFBFD),
            bodyBottom = Color(0xFFEAEFF5),
            bodyBorder = Color(0xFFD2DAE4),
            wheelSurface = Color(0xFFDDE3EC),
            wheelRim = Color(0xFFC2CBD8),
            wheelGlyph = Color(0xFF495365),
            centerTop = Color(0xFFFDFEFE),
            centerBottom = Color(0xFFEBF0F6),
            accent = Color(0xFF2475EC),
            swatchPreview = Color(0xFFF3F6FA),
            lcd = ClassicLightLcd
        )
        ChassisFinish.U2_NOIR -> ChassisPalette(
            bodyTop = Color(0xFF18191E),
            bodyBottom = Color(0xFF0C0D11),
            bodyBorder = Color(0xFF322327),
            wheelSurface = Color(0xFFC91E2F),
            wheelRim = Color(0xFF8F121E),
            wheelGlyph = Color(0xFFFFE5E8),
            centerTop = Color(0xFF22232A),
            centerBottom = Color(0xFF131419),
            accent = Color(0xFFE63946),
            swatchPreview = Color(0xFFC91E2F),
            lcd = CrimsonNoirLcd
        )
        ChassisFinish.RETRO_MONO -> ChassisPalette(
            bodyTop = Color(0xFFF4F4F0),
            bodyBottom = Color(0xFFE3E4DD),
            bodyBorder = Color(0xFFC4C7BC),
            wheelSurface = Color(0xFFE9EAE3),
            wheelRim = Color(0xFFBCC0B4),
            wheelGlyph = Color(0xFF465247),
            centerTop = Color(0xFFF7F7F3),
            centerBottom = Color(0xFFE6E8E0),
            accent = Color(0xFF2A3D2C),
            swatchPreview = Color(0xFFC5D5C4),
            lcd = RetroMono2001Lcd
        )
        ChassisFinish.PRODUCT_RED -> ChassisPalette(
            bodyTop = Color(0xFFD92638),
            bodyBottom = Color(0xFFA61423),
            bodyBorder = Color(0xFF8C0E1B),
            wheelSurface = Color(0xFFF8F9FB),
            wheelRim = Color(0xFFD1D7E0),
            wheelGlyph = Color(0xFFB31A29),
            centerTop = Color(0xFFCD1E30),
            centerBottom = Color(0xFFA31322),
            accent = Color(0xFFFF6B7A),
            swatchPreview = Color(0xFFD92638),
            lcd = CrimsonNoirLcd
        )
        ChassisFinish.COBALT_NANO -> ChassisPalette(
            bodyTop = Color(0xFF1E78E8),
            bodyBottom = Color(0xFF1252B0),
            bodyBorder = Color(0xFF0E418D),
            wheelSurface = Color(0xFFF3F7FD),
            wheelRim = Color(0xFFC4D7F5),
            wheelGlyph = Color(0xFF165DC0),
            centerTop = Color(0xFF1F74DF),
            centerBottom = Color(0xFF1452A8),
            accent = Color(0xFF54A8FF),
            swatchPreview = Color(0xFF1E78E8),
            lcd = DefaultDarkLcd
        )
        ChassisFinish.SUNSET_AMBER -> ChassisPalette(
            bodyTop = Color(0xFFE87A24),
            bodyBottom = Color(0xFFB8540E),
            bodyBorder = Color(0xFF8C3E08),
            wheelSurface = Color(0xFF231F1C),
            wheelRim = Color(0xFF4A3B30),
            wheelGlyph = Color(0xFFFFB566),
            centerTop = Color(0xFFD96D1B),
            centerBottom = Color(0xFFAD4E0B),
            accent = Color(0xFFFF922B),
            swatchPreview = Color(0xFFE87A24),
            lcd = SunsetAmberLcd
        )
        ChassisFinish.MIDNIGHT_GREEN -> ChassisPalette(
            bodyTop = Color(0xFF1D332B),
            bodyBottom = Color(0xFF10201B),
            bodyBorder = Color(0xFF2E4D42),
            wheelSurface = Color(0xFF13241E),
            wheelRim = Color(0xFF2A4A3E),
            wheelGlyph = Color(0xFFA8D9C1),
            centerTop = Color(0xFF223D33),
            centerBottom = Color(0xFF162A23),
            accent = Color(0xFF1DB954),
            swatchPreview = Color(0xFF1D332B),
            lcd = DefaultDarkLcd.copy(
                surface = Color(0xFF0D1713),
                surfaceElevated = Color(0xFF14241E),
                headerTop = Color(0xFF1B3028),
                headerBottom = Color(0xFF101E19),
                divider = Color(0xFF264237),
                highlightTop = Color(0xFF1DB954),
                highlightBottom = Color(0xFF12863B)
            )
        )
        ChassisFinish.CYBER_MIDNIGHT -> ChassisPalette(
            bodyTop = Color(0xFF1A152B),
            bodyBottom = Color(0xFF0D0B17),
            bodyBorder = Color(0xFF47337A),
            wheelSurface = Color(0xFF120F20),
            wheelRim = Color(0xFF7C3AED),
            wheelGlyph = Color(0xFFC4B5FD),
            centerTop = Color(0xFF241B40),
            centerBottom = Color(0xFF151026),
            accent = Color(0xFFA855F7),
            swatchPreview = Color(0xFF7C3AED),
            lcd = CyberVioletLcd
        )
    }
}
