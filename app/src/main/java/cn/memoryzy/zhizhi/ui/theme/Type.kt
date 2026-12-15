package cn.memoryzy.zhizhi.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import cn.memoryzy.zhizhi.R

/**
 * 标题字体：思源宋体（Noto Serif SC）SemiBold 600 的子集，只内置「知止」两个字，4.3KB。
 * 笔锋清晰的衬线字形和「知止」的安静气质更搭；这里显式声明 600，
 * 调用处用 SemiBold 时直接命中，不会触发合成加粗把笔画糊掉。
 */
val TitleFont = FontFamily(Font(R.font.zhizhi_title, weight = FontWeight.SemiBold))

// Set of Material typography styles to start with
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
    /* Other default text styles to override
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
    */
)