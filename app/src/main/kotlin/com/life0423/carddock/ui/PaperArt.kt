package com.life0423.carddock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 纸艺插图只装饰卡面，标题、图标、读数和动作仍由各卡的实际来源提供。 */
internal enum class PaperArt(val resource: Int, val cell: Int) {
    Meal(R.drawable.paper_objects, 0), Parcel(R.drawable.paper_objects, 1),
    Letter(R.drawable.paper_objects, 2), Books(R.drawable.paper_objects, 3),
    Sports(R.drawable.paper_places, 0), Map(R.drawable.paper_places, 1),
    Order(R.drawable.paper_places, 2), Flight(R.drawable.paper_places, 3),
    Clock(R.drawable.paper_time, 0), Calendar(R.drawable.paper_time, 1),
    Files(R.drawable.paper_time, 2), Calculator(R.drawable.paper_time, 3),
    Music(R.drawable.paper_media, 0), Video(R.drawable.paper_media, 1),
    Camera(R.drawable.paper_media, 2), Game(R.drawable.paper_media, 3),
    Chat(R.drawable.paper_life, 0), Photos(R.drawable.paper_life, 1),
    Shopping(R.drawable.paper_life, 2), Globe(R.drawable.paper_life, 3),
    Wallet(R.drawable.paper_studio, 0), Notes(R.drawable.paper_studio, 1),
    Weather(R.drawable.paper_studio, 2), Tools(R.drawable.paper_studio, 3),
    Stamp(R.drawable.paper_keepsakes, 0), Clip(R.drawable.paper_keepsakes, 1),
    Tape(R.drawable.paper_keepsakes, 2), Portfolio(R.drawable.paper_keepsakes, 3),
    Pickup(R.drawable.paper_templates, 0), Courier(R.drawable.paper_templates, 1),
    Train(R.drawable.paper_templates, 2), Checklist(R.drawable.paper_templates, 3),
    Messenger(R.drawable.paper_actions, 0), Apps(R.drawable.paper_actions, 1),
    Deck(R.drawable.paper_actions, 2), Widgets(R.drawable.paper_actions, 3),
}

/** 同一图集的四张插画共用一次加载和同一个可观察结果，弹层转场不会取消其中某一格的加载。 */
private class PaperSheet(scope: CoroutineScope, decode: () -> ImageBitmap) {
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    val loading = scope.launch(start = CoroutineStart.LAZY) {
        image = withContext(Dispatchers.Default) { decode() }
    }
}

private val LocalPaperSheets = staticCompositionLocalOf { emptyMap<Int, PaperSheet>() }

/** 图集首次使用时在后台解码，多个卡面共享同一份位图，离开活动后随界面一起释放。 */
@Composable
internal fun PaperIllustrations(content: @Composable () -> Unit) {
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    val sheets = remember(resources, scope) {
        PaperArt.entries.map { it.resource }.distinct().associateWith { id ->
            PaperSheet(scope) { ImageBitmap.imageResource(resources, id).also { it.prepareToDraw() } }
        }
    }
    CompositionLocalProvider(LocalPaperSheets provides sheets) { PaperSources(content) }
}

@Composable
internal fun PaperPicture(art: PaperArt, modifier: Modifier) {
    val source = LocalPaperSheets.current[art.resource]
    val sheet = source?.image
    if (sheet == null) {
        if (source != null) SideEffect { source.loading.start() }
        PaperPlaceholder(modifier)
        return
    }
    val painter = remember(sheet, art) {
        val cell = IntSize(sheet.width / 2, sheet.height / 2)
        val offset = IntOffset((art.cell % 2) * cell.width, (art.cell / 2) * cell.height)
        BitmapPainter(sheet, offset, cell, filterQuality = FilterQuality.Medium)
    }
    Image(painter, null, modifier.testTag("paper_art_${art.name}"))
}

/** 解码期用两层素纸占住图案的位置，避免短暂显示另一个应用类别或随机首字。 */
@Composable
internal fun PaperPlaceholder(modifier: Modifier) {
    val tint = DockColors.Muted.copy(alpha = .09f)
    Box(modifier, contentAlignment = Alignment.Center) {
        val page = Modifier.fillMaxSize(.62f).aspectRatio(1f)
        Box(page.rotate(7f).background(tint, RoundedCornerShape(15)))
        Box(page.rotate(-6f).background(tint, RoundedCornerShape(15)))
    }
}

internal data class DeckEntry(val id: String, val title: String, val card: CardRecord? = null)

/** 示例仅用于体验手势和手动比价。没有来源授权，不派发真实操作。 */
internal val lunchExample = listOf(
    DeckEntry("lunch_meituan", "美团"),
    DeckEntry("lunch_jd", "京东秒送"),
    DeckEntry("lunch_taobao", "淘宝闪购"),
)

@Composable
internal fun DeckIcon(entry: DeckEntry, size: Dp) {
    val card = entry.card
    val shape = RoundedCornerShape(size * 0.27f)
    if (card == null) {
        // 示例采用餐盘、配送、购物的线索，不冒用已安装应用的图标。
        val paper = when (entry.id) {
            "lunch_meituan" -> Color(0xFFFFC527)
            "lunch_jd" -> Color(0xFFDC342F)
            else -> Color(0xFFED621A)
        }
        val paint = Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(paper, Color.White, .18f), paper))
        Box(Modifier.size(size).clip(shape).background(paint), contentAlignment = Alignment.Center) {
            when (entry.id) {
                "lunch_meituan" -> Canvas(Modifier.fillMaxSize(.70f)) {
                    val length = this.size.minDimension
                    val ink = Color(0xFF55320D)
                    val weight = length * .085f
                    drawArc(ink, 180f, 180f, false, Offset(.13f * length, .31f * length),
                        Size(.74f * length, .72f * length), style = Stroke(weight, cap = StrokeCap.Round))
                    drawCircle(ink, .065f * length, Offset(.5f * length, .19f * length))
                    drawLine(ink, Offset(.07f * length, .72f * length), Offset(.93f * length, .72f * length),
                        weight, cap = StrokeCap.Round)
                    drawLine(ink, Offset(.24f * length, .86f * length), Offset(.76f * length, .86f * length),
                        weight, cap = StrokeCap.Round)
                }
                "lunch_jd" -> Icon(DockIcons.LocalShipping, null, Modifier.fillMaxSize(.70f), Color.White)
                else -> Icon(Icons.Rounded.ShoppingCart, null, Modifier.fillMaxSize(.65f), Color.White)
            }
        }
        return
    }
    CardSourceIcon(card, size)
}

/** 封面、卡组和组内预览共用相同的来源图标。 */
@Composable
internal fun CardSourceIcon(card: CardRecord, size: Dp) {
    val icon = rememberPaperSource(card.paperKey)?.icon
    val art = card.templateArt
    if (icon == null && art != null) {
        PaperPicture(art, Modifier.size(size))
        return
    }
    val shape = RoundedCornerShape(size * 0.27f)
    Box(Modifier.size(size).clip(shape).background(DockColors.AccentSoft), contentAlignment = Alignment.Center) {
        if (icon != null) Image(icon, null, Modifier.fillMaxSize())
        else Icon(
            when {
                card.page?.url != null -> DockIcons.Globe
                card.kind == TemplateKind.EXPRESS -> DockIcons.Inventory2
                card.page != null -> DockIcons.AppWindow
                else -> card.kind.icon()
            },
            null, Modifier.fillMaxSize(0.57f), tint = DockColors.Accent,
        )
    }
}
