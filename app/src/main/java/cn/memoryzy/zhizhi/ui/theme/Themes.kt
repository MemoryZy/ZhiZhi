package cn.memoryzy.zhizhi.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 主题配色方案。每套都有亮色与暗色两版，风格与「拾光」保持一致：
 * 主色只承担强调作用，大面积仍是低饱和的纯净底色 + 无阴影卡片。
 */
data class ThemePack(
    val key: String,
    val label: String,
    val light: ColorScheme,
    val dark: ColorScheme
)

private fun makePack(
    key: String,
    label: String,
    lightPrimary: Long,
    lightContainer: Long,
    lightOnContainer: Long,
    lightChip: Long,
    lightBg: Long,
    lightSurface: Long,
    lightInk: Long,
    lightInkSoft: Long,
    lightLine: Long,
    darkPrimary: Long,
    darkContainer: Long,
    darkOnContainer: Long,
    darkChip: Long,
    darkBg: Long,
    darkSurface: Long,
    darkInk: Long,
    darkInkSoft: Long,
    darkLine: Long
): ThemePack {
    val light = lightColorScheme(
        primary = Color(lightPrimary),
        onPrimary = Color.White,
        primaryContainer = Color(lightContainer),
        onPrimaryContainer = Color(lightOnContainer),
        secondary = Color(lightPrimary),
        onSecondary = Color.White,
        secondaryContainer = Color(lightContainer),
        onSecondaryContainer = Color(lightOnContainer),
        background = Color(lightBg),
        onBackground = Color(lightInk),
        surface = Color(lightSurface),
        onSurface = Color(lightInk),
        surfaceVariant = Color(lightChip),
        onSurfaceVariant = Color(lightInkSoft),
        outline = Color(lightLine),
        outlineVariant = Color(lightLine),
        error = Color(0xFFD6494B),
        onError = Color.White
    )
    val dark = darkColorScheme(
        primary = Color(darkPrimary),
        onPrimary = Color(darkBg),
        primaryContainer = Color(darkContainer),
        onPrimaryContainer = Color(darkOnContainer),
        secondary = Color(darkPrimary),
        onSecondary = Color(darkBg),
        secondaryContainer = Color(darkContainer),
        onSecondaryContainer = Color(darkOnContainer),
        background = Color(darkBg),
        onBackground = Color(darkInk),
        surface = Color(darkSurface),
        onSurface = Color(darkInk),
        surfaceVariant = Color(darkChip),
        onSurfaceVariant = Color(darkInkSoft),
        outline = Color(darkLine),
        outlineVariant = Color(darkLine),
        error = Color(0xFFFF8E8E),
        onError = Color(0xFF3A0A0B)
    )
    return ThemePack(key, label, light, dark)
}

/** 蔚蓝：原主题，默认配色 */
val AzurePack = makePack(
    key = "azure", label = "蔚蓝",
    lightPrimary = 0xFF2C64F4, lightContainer = 0xFFE8F0FF, lightOnContainer = 0xFF1B49C4,
    lightChip = 0xFFEEF3FB, lightBg = 0xFFF4F7FC, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF131C29, lightInkSoft = 0xFF66738A, lightLine = 0xFFE4EBF6,
    darkPrimary = 0xFF8FB6FF, darkContainer = 0xFF1D3155, darkOnContainer = 0xFFDCE9FF,
    darkChip = 0xFF212B3A, darkBg = 0xFF0A0F17, darkSurface = 0xFF171F2B,
    darkInk = 0xFFF0F4FB, darkInkSoft = 0xFFAFBDD0, darkLine = 0xFF2C3849
)

/** 晴空：更清浅的天蓝 */
val SkyPack = makePack(
    key = "sky", label = "晴空",
    lightPrimary = 0xFF0A62D0, lightContainer = 0xFFD6E3FF, lightOnContainer = 0xFF001A41,
    lightChip = 0xFFEDF2FD, lightBg = 0xFFF7FAFF, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF101826, lightInkSoft = 0xFF5C6B84, lightLine = 0xFFE1E9F6,
    darkPrimary = 0xFFA6C8FF, darkContainer = 0xFF004493, darkOnContainer = 0xFFD6E3FF,
    darkChip = 0xFF1C2A3E, darkBg = 0xFF0B1220, darkSurface = 0xFF16202F,
    darkInk = 0xFFEDF3FC, darkInkSoft = 0xFFA8B7CB, darkLine = 0xFF27344A
)

/** 黛紫 */
val VioletPack = makePack(
    key = "violet", label = "黛紫",
    lightPrimary = 0xFF6750A4, lightContainer = 0xFFEADDFF, lightOnContainer = 0xFF21005D,
    lightChip = 0xFFF0EDF9, lightBg = 0xFFF8F6FD, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF1B1823, lightInkSoft = 0xFF675F7B, lightLine = 0xFFE6E1F0,
    darkPrimary = 0xFFD2BCFC, darkContainer = 0xFF4C3889, darkOnContainer = 0xFFE9DDFF,
    darkChip = 0xFF272232, darkBg = 0xFF100E15, darkSurface = 0xFF1A1723,
    darkInk = 0xFFECE9F2, darkInkSoft = 0xFFB7AFC7, darkLine = 0xFF2E2A3A
)

/** 松绿 */
val PinePack = makePack(
    key = "pine", label = "松绿",
    lightPrimary = 0xFF2E6A45, lightContainer = 0xFFB0F1C2, lightOnContainer = 0xFF00210F,
    lightChip = 0xFFEAF3EC, lightBg = 0xFFF5FAF6, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF16201A, lightInkSoft = 0xFF5D6E63, lightLine = 0xFFE0EBE3,
    darkPrimary = 0xFF96D5A9, darkContainer = 0xFF12512E, darkOnContainer = 0xFFB1F1C5,
    darkChip = 0xFF1F2C24, darkBg = 0xFF0B1310, darkSurface = 0xFF152019,
    darkInk = 0xFFE7F1E9, darkInkSoft = 0xFFA6BBAE, darkLine = 0xFF26362C
)

/** 珊瑚 */
val CoralPack = makePack(
    key = "coral", label = "珊瑚",
    lightPrimary = 0xFF984061, lightContainer = 0xFFFFD9E2, lightOnContainer = 0xFF3E001D,
    lightChip = 0xFFFBE9ED, lightBg = 0xFFFEF7F8, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF221A1C, lightInkSoft = 0xFF74646A, lightLine = 0xFFF0E2E6,
    darkPrimary = 0xFFFEB1C9, darkContainer = 0xFF7D2649, darkOnContainer = 0xFFFED9E4,
    darkChip = 0xFF2E2126, darkBg = 0xFF140F11, darkSurface = 0xFF1F181A,
    darkInk = 0xFFF2E9EB, darkInkSoft = 0xFFC4B0B6, darkLine = 0xFF382A2E
)

/** 青碧 */
val TealPack = makePack(
    key = "teal", label = "青碧",
    lightPrimary = 0xFF00696E, lightContainer = 0xFF9CF1F6, lightOnContainer = 0xFF002022,
    lightChip = 0xFFE6F2F2, lightBg = 0xFFF5FBFB, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF14201F, lightInkSoft = 0xFF526663, lightLine = 0xFFDDECEC,
    darkPrimary = 0xFF83D4D8, darkContainer = 0xFF0B4F52, darkOnContainer = 0xFF9FF0F5,
    darkChip = 0xFF1B2C2D, darkBg = 0xFF091312, darkSurface = 0xFF13201F,
    darkInk = 0xFFE4F1F0, darkInkSoft = 0xFFA2B8B7, darkLine = 0xFF243634
)

/** 素墨：低饱和的灰紫，适合不想被颜色打扰的人 */
val MonoPack = makePack(
    key = "mono", label = "素墨",
    lightPrimary = 0xFF4A4459, lightContainer = 0xFFE6E0F0, lightOnContainer = 0xFF1A1626,
    lightChip = 0xFFEEEBF3, lightBg = 0xFFF9F8FB, lightSurface = 0xFFFFFFFF,
    lightInk = 0xFF1B1A1F, lightInkSoft = 0xFF63606C, lightLine = 0xFFE5E3EA,
    darkPrimary = 0xFFCAC3DC, darkContainer = 0xFF4A4459, darkOnContainer = 0xFFE7DFF8,
    darkChip = 0xFF2A2830, darkBg = 0xFF0E0D11, darkSurface = 0xFF19181E,
    darkInk = 0xFFEDEBF1, darkInkSoft = 0xFFB6B2C0, darkLine = 0xFF2C2A33
)

val AllThemePacks: List<ThemePack> = listOf(
    AzurePack, SkyPack, VioletPack, PinePack, CoralPack, TealPack, MonoPack
)

fun themePackFor(key: String): ThemePack =
    AllThemePacks.firstOrNull { it.key == key } ?: AzurePack