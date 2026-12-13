from dataclasses import dataclass
from typing import Dict, List, Tuple

RGB = Tuple[int, int, int]


@dataclass(frozen=True)
class LcdPalette:
    bezel: RGB
    surface: RGB
    surface_elevated: RGB
    header_top: RGB
    header_bottom: RGB
    divider: RGB
    text_primary: RGB
    text_secondary: RGB
    text_muted: RGB
    highlight_top: RGB
    highlight_bottom: RGB
    on_highlight: RGB
    lyric_glow: RGB


@dataclass(frozen=True)
class HardwareTheme:
    key: str
    label: str
    subtitle: str
    body_top: RGB
    body_bottom: RGB
    body_border: RGB
    wheel_surface: RGB
    wheel_rim: RGB
    wheel_glyph: RGB
    center_top: RGB
    center_bottom: RGB
    accent: RGB
    swatch: RGB
    lcd: LcdPalette


SPOTIFY_EMERALD: RGB = (29, 185, 84)
WARNING_AMBER: RGB = (244, 183, 64)
ERROR_ROSE: RGB = (255, 107, 122)

DEFAULT_DARK_LCD = LcdPalette(
    bezel=(10, 12, 16),
    surface=(16, 20, 28),
    surface_elevated=(23, 29, 40),
    header_top=(33, 41, 56),
    header_bottom=(20, 26, 36),
    divider=(38, 48, 66),
    text_primary=(243, 246, 251),
    text_secondary=(154, 167, 189),
    text_muted=(99, 112, 135),
    highlight_top=(62, 146, 255),
    highlight_bottom=(29, 108, 224),
    on_highlight=(255, 255, 255),
    lyric_glow=(84, 232, 155),
)

CLASSIC_LIGHT_LCD = LcdPalette(
    bezel=(28, 32, 41),
    surface=(245, 248, 252),
    surface_elevated=(231, 238, 247),
    header_top=(220, 229, 242),
    header_bottom=(200, 213, 232),
    divider=(186, 200, 220),
    text_primary=(19, 27, 38),
    text_secondary=(71, 87, 110),
    text_muted=(116, 132, 156),
    highlight_top=(66, 149, 255),
    highlight_bottom=(27, 105, 220),
    on_highlight=(255, 255, 255),
    lyric_glow=(14, 143, 78),
)

RETRO_MONO_LCD = LcdPalette(
    bezel=(36, 43, 39),
    surface=(197, 213, 196),
    surface_elevated=(181, 199, 180),
    header_top=(178, 197, 177),
    header_bottom=(161, 182, 160),
    divider=(131, 153, 130),
    text_primary=(24, 36, 25),
    text_secondary=(49, 68, 51),
    text_muted=(81, 102, 83),
    highlight_top=(42, 61, 44),
    highlight_bottom=(24, 38, 25),
    on_highlight=(210, 227, 209),
    lyric_glow=(20, 36, 22),
)

CRIMSON_NOIR_LCD = LcdPalette(
    bezel=(10, 12, 16),
    surface=(18, 14, 16),
    surface_elevated=(29, 21, 24),
    header_top=(43, 25, 30),
    header_bottom=(24, 15, 18),
    divider=(59, 36, 43),
    text_primary=(243, 246, 251),
    text_secondary=(176, 154, 160),
    text_muted=(115, 92, 99),
    highlight_top=(230, 57, 70),
    highlight_bottom=(179, 30, 44),
    on_highlight=(255, 255, 255),
    lyric_glow=(255, 107, 122),
)

SUNSET_AMBER_LCD = LcdPalette(
    bezel=(12, 10, 8),
    surface=(21, 18, 14),
    surface_elevated=(33, 27, 20),
    header_top=(48, 36, 24),
    header_bottom=(28, 22, 15),
    divider=(66, 51, 34),
    text_primary=(247, 244, 238),
    text_secondary=(189, 171, 148),
    text_muted=(125, 108, 88),
    highlight_top=(255, 146, 43),
    highlight_bottom=(217, 107, 12),
    on_highlight=(255, 255, 255),
    lyric_glow=(255, 184, 77),
)

EMERALD_LCD = LcdPalette(
    bezel=(10, 12, 16),
    surface=(13, 23, 19),
    surface_elevated=(20, 36, 30),
    header_top=(27, 48, 40),
    header_bottom=(16, 30, 25),
    divider=(38, 66, 55),
    text_primary=(240, 249, 244),
    text_secondary=(152, 186, 170),
    text_muted=(95, 125, 112),
    highlight_top=(29, 185, 84),
    highlight_bottom=(18, 134, 59),
    on_highlight=(255, 255, 255),
    lyric_glow=(84, 232, 155),
)

CYBER_VIOLET_LCD = LcdPalette(
    bezel=(10, 9, 18),
    surface=(15, 13, 24),
    surface_elevated=(24, 20, 40),
    header_top=(36, 29, 60),
    header_bottom=(20, 16, 35),
    divider=(54, 44, 88),
    text_primary=(243, 240, 255),
    text_secondary=(166, 156, 204),
    text_muted=(108, 97, 145),
    highlight_top=(168, 85, 247),
    highlight_bottom=(124, 58, 237),
    on_highlight=(255, 255, 255),
    lyric_glow=(56, 189, 248),
)

THEMES: List[HardwareTheme] = [
    HardwareTheme(
        key="SILVER",
        label="Brushed Silver",
        subtitle="Classic anodized aluminum",
        body_top=(231, 235, 240),
        body_bottom=(199, 207, 217),
        body_border=(169, 178, 190),
        wheel_surface=(246, 248, 250),
        wheel_rim=(179, 188, 200),
        wheel_glyph=(90, 101, 119),
        center_top=(225, 230, 236),
        center_bottom=(205, 213, 223),
        accent=(29, 108, 224),
        swatch=(210, 218, 227),
        lcd=DEFAULT_DARK_LCD,
    ),
    HardwareTheme(
        key="GRAPHITE",
        label="Space Graphite",
        subtitle="Matte titanium dark",
        body_top=(43, 48, 58),
        body_bottom=(25, 29, 36),
        body_border=(60, 67, 82),
        wheel_surface=(21, 24, 31),
        wheel_rim=(54, 61, 75),
        wheel_glyph=(184, 194, 212),
        center_top=(46, 52, 64),
        center_bottom=(32, 37, 46),
        accent=SPOTIFY_EMERALD,
        swatch=(43, 48, 58),
        lcd=DEFAULT_DARK_LCD,
    ),
    HardwareTheme(
        key="CLASSIC_WHITE",
        label="Classic White",
        subtitle="5th-gen glossy pearl",
        body_top=(250, 251, 253),
        body_bottom=(234, 239, 245),
        body_border=(210, 218, 228),
        wheel_surface=(221, 227, 236),
        wheel_rim=(194, 203, 216),
        wheel_glyph=(73, 83, 101),
        center_top=(253, 254, 254),
        center_bottom=(235, 240, 246),
        accent=(36, 117, 236),
        swatch=(243, 246, 250),
        lcd=CLASSIC_LIGHT_LCD,
    ),
    HardwareTheme(
        key="U2_NOIR",
        label="Noir Crimson",
        subtitle="Jet black + red click wheel",
        body_top=(24, 25, 30),
        body_bottom=(12, 13, 17),
        body_border=(50, 35, 39),
        wheel_surface=(201, 30, 47),
        wheel_rim=(143, 18, 30),
        wheel_glyph=(255, 229, 232),
        center_top=(34, 35, 42),
        center_bottom=(19, 20, 25),
        accent=(230, 57, 70),
        swatch=(201, 30, 47),
        lcd=CRIMSON_NOIR_LCD,
    ),
    HardwareTheme(
        key="RETRO_MONO",
        label="Retro Mono 2001",
        subtitle="Nostalgic green LCD classic",
        body_top=(244, 244, 240),
        body_bottom=(227, 228, 221),
        body_border=(196, 199, 188),
        wheel_surface=(233, 234, 227),
        wheel_rim=(188, 192, 180),
        wheel_glyph=(70, 82, 71),
        center_top=(247, 247, 243),
        center_bottom=(230, 232, 224),
        accent=(42, 61, 44),
        swatch=(197, 213, 196),
        lcd=RETRO_MONO_LCD,
    ),
    HardwareTheme(
        key="PRODUCT_RED",
        label="Studio Crimson",
        subtitle="Anodized ruby + frost wheel",
        body_top=(217, 38, 56),
        body_bottom=(166, 20, 35),
        body_border=(140, 14, 27),
        wheel_surface=(248, 249, 251),
        wheel_rim=(209, 215, 224),
        wheel_glyph=(179, 26, 41),
        center_top=(205, 30, 48),
        center_bottom=(163, 19, 34),
        accent=(255, 107, 122),
        swatch=(217, 38, 56),
        lcd=CRIMSON_NOIR_LCD,
    ),
    HardwareTheme(
        key="COBALT_NANO",
        label="Cobalt Nano",
        subtitle="Electric blue + pearl wheel",
        body_top=(30, 120, 232),
        body_bottom=(18, 82, 176),
        body_border=(14, 65, 141),
        wheel_surface=(243, 247, 253),
        wheel_rim=(196, 215, 245),
        wheel_glyph=(22, 93, 192),
        center_top=(31, 116, 223),
        center_bottom=(20, 82, 168),
        accent=(84, 168, 255),
        swatch=(30, 120, 232),
        lcd=DEFAULT_DARK_LCD,
    ),
    HardwareTheme(
        key="SUNSET_AMBER",
        label="Sunset Amber",
        subtitle="Warm copper + slate wheel",
        body_top=(232, 122, 36),
        body_bottom=(184, 84, 14),
        body_border=(140, 62, 8),
        wheel_surface=(35, 31, 28),
        wheel_rim=(74, 59, 48),
        wheel_glyph=(255, 181, 102),
        center_top=(217, 109, 27),
        center_bottom=(173, 78, 11),
        accent=(255, 146, 43),
        swatch=(232, 122, 36),
        lcd=SUNSET_AMBER_LCD,
    ),
    HardwareTheme(
        key="MIDNIGHT_GREEN",
        label="Studio Emerald",
        subtitle="Deep forest + green accent",
        body_top=(29, 51, 43),
        body_bottom=(16, 32, 27),
        body_border=(46, 77, 66),
        wheel_surface=(19, 36, 30),
        wheel_rim=(42, 74, 62),
        wheel_glyph=(168, 217, 193),
        center_top=(34, 61, 51),
        center_bottom=(22, 42, 35),
        accent=SPOTIFY_EMERALD,
        swatch=(29, 51, 43),
        lcd=EMERALD_LCD,
    ),
    HardwareTheme(
        key="CYBER_MIDNIGHT",
        label="Cyber Violet",
        subtitle="Obsidian + neon violet LCD",
        body_top=(26, 21, 43),
        body_bottom=(13, 11, 23),
        body_border=(71, 51, 122),
        wheel_surface=(18, 15, 32),
        wheel_rim=(124, 58, 237),
        wheel_glyph=(196, 181, 253),
        center_top=(36, 27, 64),
        center_bottom=(21, 16, 38),
        accent=(168, 85, 247),
        swatch=(124, 58, 237),
        lcd=CYBER_VIOLET_LCD,
    ),
]

THEMES_BY_KEY: Dict[str, HardwareTheme] = {t.key: t for t in THEMES}


def get_theme(key: str) -> HardwareTheme:
    return THEMES_BY_KEY.get(key, THEMES[0])
