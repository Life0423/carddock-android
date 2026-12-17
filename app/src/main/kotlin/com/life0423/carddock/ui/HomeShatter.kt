package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CompletableDeferred
import kotlin.math.abs

/** 只在选中一张卡、等待确认时截取其已绘制的卡面，不读取原图或其他窗口，不写文件。 */
internal data class HomeImprint(val id: String, val bounds: Rect, val face: ImageBitmap)

/** 首页选择模式与长按组卡分开。卡组只能先选成员，绝不把卡组 ID 传给删卡接口。 */
@Stable
internal class HomeShatter {
    var choosing by mutableStateOf(false)
        private set
    private var memberOf by mutableStateOf<String?>(null)
    private var selected by mutableStateOf<String?>(null)
    private var imprint: HomeImprint? = null

    private fun close() {
        choosing = false
        selected = null
        memberOf = null
        imprint = null
    }

    @Composable
    fun Toggle() {
        val tint = if (choosing) DockColors.Accent else DockColors.Text
        TextButton(onClick = { if (choosing) close() else choosing = true },
            contentPadding = PaddingValues(horizontal = 7.dp), modifier = Modifier.testTag("home_shatter")) {
            if (!choosing) {
                Canvas(Modifier.size(19.dp)) {
                    val w = size.width
                    val stroke = Stroke(1.5.dp.toPx())
                    drawRoundRect(tint, Offset(.15f*w, .08f*w), androidx.compose.ui.geometry.Size(.7f*w, .84f*w),
                        androidx.compose.ui.geometry.CornerRadius(.12f*w), style = stroke)
                    drawPath(Path().apply {
                        moveTo(.58f*w,.08f*w); lineTo(.37f*w,.48f*w)
                        lineTo(.62f*w,.48f*w); lineTo(.43f*w,.92f*w)
                    }, tint, style = stroke)
                }
                Spacer(Modifier.width(3.dp))
            }
            Text(if (choosing) "取消碎卡" else "碎卡", color = tint, fontWeight = FontWeight.Medium)
        }
    }

    @Composable
    private fun BoxScope.Choice(label: String, title: String, tag: String, pick: () -> Unit) {
        Box(Modifier.matchParentSize().border(1.dp, DockColors.Error.copy(alpha = .45f), RoundedCornerShape(19.dp))
            .testTag(tag).clickable(onClickLabel = "$label · $title", role = Role.Button, onClick = pick)) {
            Surface(Modifier.align(Alignment.TopEnd).padding(7.dp), shape = RoundedCornerShape(13.dp),
                color = DockColors.Surface, shadowElevation = 3.dp) {
                Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = DockColors.Error,
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    @Composable
    fun BoxScope.GroupChoice(group: CompareGroup) =
        Choice("选择成员", group.name, "shatter_group_${group.id}") { memberOf = group.id }

    @Composable
    fun Tile(card: CardRecord, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
        Box(modifier) {
            // 不切换内容的组合位置，避免选卡时重建网页或重新绑定小组件。
            val mask = if (choosing) Modifier.clearAndSetSemantics { } else Modifier
            val image = if (selected == card.id && LocalView.current.isHardwareAccelerated &&
                android.animation.ValueAnimator.areAnimatorsEnabled()) imprintModifier(card.id) else Modifier
            Box(mask.then(image), propagateMinConstraints = true, content = content)
            if (choosing) Choice("碎卡", card.spaceTitle, "shatter_${card.id}") { selected = card.id }
        }
    }

    /** 单次复制发生在确认弹窗后方。若还未绘制或卡片已移出屏幕，仍可正常删除。 */
    @Composable
    private fun imprintModifier(id: String): Modifier {
        val layer = rememberGraphicsLayer()
        val origins = LocalCardOrigins.current
        val ready = remember(id) { CompletableDeferred<Unit>() }
        LaunchedEffect(id) {
            ready.await()
            val bounds = origins.bounds(id) ?: return@LaunchedEffect
            // 网格会裁掉屏幕外的半张卡，不把完整卡面压缩进露出的区域。
            if (abs(layer.size.width - bounds.width) > 2f || abs(layer.size.height - bounds.height) > 2f) return@LaunchedEffect
            val image = layer.toImageBitmap()
            if (selected == id) imprint = HomeImprint(id, bounds, image)
        }
        return Modifier.drawWithContent {
            if (ready.isCompleted) drawContent() else {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                ready.complete(Unit)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun Dialogs(byId: Map<String, CardRecord>, groups: List<CompareGroup>, remove: (String, HomeImprint?) -> Unit) {
        if (!choosing) return
        BackHandler { close() }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            onPauseOrDispose { imprint = null }
        }
        val group = groups.firstOrNull { it.id == memberOf }
        if (group != null) ModalBottomSheet(onDismissRequest = { memberOf = null }, containerColor = DockColors.Surface) {
            Text("从「${group.name}」选择一张卡", Modifier.padding(horizontal = 18.dp),
                style = MaterialTheme.typography.titleMedium, color = DockColors.Text)
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 12.dp)) {
                items(group.memberCardIds.mapNotNull { byId[it] }, key = { it.id }) { card ->
                    Row(Modifier.fillMaxWidth().testTag("shatter_member_${card.id}").clickable {
                        memberOf = null
                        selected = card.id
                    }.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        CardSourceIcon(card, 32.dp)
                        Text(card.spaceTitle, Modifier.weight(1f).padding(horizontal = 12.dp),
                            color = DockColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("碎卡", color = DockColors.Error)
                    }
                }
            }
        }
        val card = byId[selected] ?: return
        ConfirmCardDeletion(card, ::close, shatter = true) {
            val tile = imprint?.takeIf { it.id == card.id }
            close()
            remove(card.id, tile)
        }
    }
}
