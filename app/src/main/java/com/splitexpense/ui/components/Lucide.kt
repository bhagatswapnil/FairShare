package com.splitexpense.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.splitexpense.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.util.color

/**
 * Lucide icons (lucide.dev, ISC licence) bundled as vector drawables `res/drawable/lc_*.xml`:
 * 24 dp, 2 dp stroke, round caps and joins. Tint them with Icon(tint = …) like any icon.
 * The set is the one the design uses (design_handoff_fairshare_redesign/FS Icon.dc.html).
 */
object Lucide {
    val ArrowLeft: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_arrow_left)
    val Bed: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_bed)
    val ShoppingBasket: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_shopping_basket)
    val ArrowUpRight: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_arrow_up_right)
    val Calendar: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_calendar)
    val Camera: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_camera)
    val ChartPie: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_chart_pie)
    val Check: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_check)
    val ChevronDown: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_chevron_down)
    val ChevronRight: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_chevron_right)
    val ChevronUp: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_chevron_up)
    val Clapperboard: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_clapperboard)
    val Clipboard: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_clipboard)
    val Coffee: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_coffee)
    val Coins: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_coins)
    val Download: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_download)
    val EllipsisVertical: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_ellipsis_vertical)
    val Eye: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_eye)
    val EyeOff: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_eye_off)
    val FileText: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_file_text)
    val Heart: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_heart)
    val Image: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_image)
    val Info: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_info)
    val Key: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_key)
    val Lightbulb: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_lightbulb)
    val Link: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_link)
    val LoaderCircle: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_loader_circle)
    val Lock: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_lock)
    val Minus: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_minus)
    val Palette: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_palette)
    val Pencil: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_pencil)
    val Percent: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_percent)
    val Plane: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_plane)
    val Plus: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_plus)
    val Receipt: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_receipt)
    val Scale: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_scale)
    val ScanLine: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_scan_line)
    val Search: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_search)
    val Settings2: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_settings_2)
    val Shapes: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_shapes)
    val Share2: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_share_2)
    val ShoppingCart: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_shopping_cart)
    val Trash: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_trash)
    val TriangleAlert: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_triangle_alert)
    val Undo2: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_undo_2)
    val Unlink: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_unlink)
    val Upload: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_upload)
    val User: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_user)
    val UserPlus: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_user_plus)
    val Users: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_users)
    val Utensils: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_utensils)
    val Wine: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_wine)
    val X: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lc_x)
}

/** The category's Lucide icon (README › Category chips). */
val Category.lucideIcon: ImageVector
    @Composable get() = when (this) {
        Category.FOOD -> Lucide.Utensils
        Category.GROCERIES -> Lucide.ShoppingBasket
        Category.TRAVEL -> Lucide.Plane
        Category.STAY -> Lucide.Bed
        Category.UTILITIES -> Lucide.Lightbulb
        Category.ENTERTAINMENT -> Lucide.Clapperboard
        Category.SHOPPING -> Lucide.ShoppingCart
        Category.HEALTH -> Lucide.Heart
        Category.DRINKS -> Lucide.Wine
        Category.BEVERAGES -> Lucide.Coffee
        Category.OTHER -> Lucide.Shapes
    }

/** The category's icon on its tile, both tinted with the category colour (every accent, incl. Ink). */
@Composable
fun CategoryIconTile(category: Category, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val p = com.splitexpense.ui.theme.LocalPalette.current
    val (tile, icon) = com.splitexpense.ui.theme.categoryTileColors(category.color(), p.isDark)
    IconTile(category.lucideIcon, modifier, size = size, container = tile, tint = icon)
}
