package cn.memoryzy.zhizhi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.memoryzy.zhizhi.R

/**
 * 内置的替换图标：一块低饱和底色 + 白色实心图标，
 * 形状和列表里的应用图标一致，换上去不会显得突兀。
 * 图标全部用自带的 vector，笔画更厚一点，小尺寸下也不发虚。
 */
data class AliasIcon(
    val key: String,
    val label: String,
    val color: Color,
    val drawable: Int = 0,
    val vector: ImageVector? = null
)

val AliasIcons: List<AliasIcon> = listOf(
    AliasIcon("moon", "月亮", Color(0xFF4A6086), drawable = R.drawable.ic_moon),
    AliasIcon("note", "备忘", Color(0xFFB08347), drawable = R.drawable.ic_note),
    AliasIcon("star", "星标", Color(0xFF6E5F9E), drawable = R.drawable.ic_star),
    AliasIcon("mail", "邮件", Color(0xFF3F7C9B), drawable = R.drawable.ic_mail),
    AliasIcon("lock", "锁", Color(0xFF55636F), drawable = R.drawable.ic_lock),
    AliasIcon("cart", "购物", Color(0xFF3F7A55), drawable = R.drawable.ic_cart),
    AliasIcon("heart", "收藏", Color(0xFFA85A73), drawable = R.drawable.ic_heart),
    AliasIcon("book", "阅读", Color(0xFF68758C), drawable = R.drawable.ic_book),
    AliasIcon("camera", "相机", Color(0xFF7A6E63), drawable = R.drawable.ic_camera),
    AliasIcon("music", "音乐", Color(0xFF8B5F86), drawable = R.drawable.ic_music),
    AliasIcon("cloud", "云盘", Color(0xFF5D7FA3), drawable = R.drawable.ic_cloud)
)

fun aliasIconOf(key: String): AliasIcon? =
    if (key.isBlank()) null else AliasIcons.firstOrNull { it.key == key }

/** 按内置图标 key 画一个应用图标样式的方块；key 无效就什么都不画 */
@Composable
fun AliasIconImage(icon: AliasIcon, size: Int, dim: Boolean = false) {
    // 方块底色没法用 colorFilter 去色，就按原色算一个同亮度的灰
    val bg = if (dim) grayOf(icon.color) else icon.color
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 3.3f).dp))
            .background(bg)
            .alpha(if (dim) 0.5f else 1f),
        contentAlignment = Alignment.Center
    ) {
        val inner = Modifier.size((size * 0.56f).dp)
        when {
            icon.drawable != 0 -> Icon(
                painterResource(icon.drawable),
                contentDescription = null,
                tint = Color.White,
                modifier = inner
            )

            icon.vector != null -> Icon(
                icon.vector,
                contentDescription = null,
                tint = Color.White,
                modifier = inner
            )
        }
    }
}

/** 同亮度灰：保留原本的深浅关系，去色后不会糊成一片 */
private fun grayOf(color: Color): Color {
    val l = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    val g = (l * 0.62f + 0.16f).coerceIn(0f, 1f)
    return Color(g, g, g)
}