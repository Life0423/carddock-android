package com.life0423.carddock.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors

/** 会话跟随卡面。缩略图只读封面，绝不再挂载一份可操作的小组件。 */
@Composable
internal fun BotAvatar(card: CardRecord?, modifier: Modifier) {
    if (card == null) PaperPicture(PaperArt.Messenger, modifier)
    else CardPortrait(card, rememberAppCover(card), modifier)
}

@Composable
private fun MessengerFlight() {
    val flight = remember { Animatable(0f) }
    LaunchedEffect(Unit) { flight.animateTo(1f, spring(dampingRatio = .78f, stiffness = 105f)) }
    val line = DockColors.Accent.copy(alpha = .38f)
    val wingSpan = if (LocalDensity.current.fontScale > 1.2f) 108.dp else 150.dp
    Box(Modifier.widthIn(max = wingSpan * 2.13f).fillMaxWidth().height(wingSpan).drawWithCache {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(.01f * w, .72f * h)
            cubicTo(.13f * w, .84f * h, .23f * w, .48f * h, .16f * w, .47f * h)
            cubicTo(.09f * w, .46f * h, .14f * w, .82f * h, .34f * w, .64f * h)
        }
        val stitch = Stroke(1.45.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())))
        onDrawBehind { drawPath(path, line, style = stitch, alpha = flight.value.coerceIn(0f, 1f)) }
    }, contentAlignment = Alignment.Center) {
        PaperPicture(PaperArt.Messenger, Modifier.size(wingSpan).graphicsLayer {
            val t = 1f - flight.value
            translationX = -size.width * (.06f + .4f * t)
            translationY = size.height * t * .14f
            rotationZ = -7f * t
        })
    }
}

/** 只有等待真实请求时才持续运动，系统关闭动画时保留静态图标和状态文字。 */
@Composable
internal fun AssistantWorking() {
    val motion = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val lift = if (motion?.scaleFactor == 0f) null else
        rememberInfiniteTransition(label = "回复").animateFloat(
            initialValue = -1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(610), RepeatMode.Reverse), label = "纸燕起伏",
        )
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperPicture(PaperArt.Messenger, Modifier.size(36.dp).graphicsLayer {
            val position = lift?.value ?: 0f
            translationY = size.height * .08f * position
            rotationZ = 5f * position
        })
        Text("正在回复…", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun AssistantWelcome(
    card: CardRecord?, hasCards: Boolean, composing: Boolean, modifier: Modifier,
    onBrowseTemplates: () -> Unit, onOpenCard: (String) -> Unit, onPrompt: (String) -> Unit,
) {
    Column(
        modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            composing -> BotAvatar(card, Modifier.size(68.dp))
            card == null -> MessengerFlight()
            else -> BotAvatar(card, Modifier.size(120.dp))
        }
        Spacer(Modifier.height(10.dp))
        val heading = card?.spaceTitle ?: if (hasCards) "想找哪张卡？" else "从第一张卡开始"
        Text(heading, style = MaterialTheme.typography.headlineMedium, color = DockColors.Text,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val field = card?.previewField()
        val hint = when {
            card != null -> field?.let { "${it.label} · ${it.value}" } ?: card.routeSubtitle ?: card.page?.widget?.appName
            hasCards -> "输入名称或关键词，查找本机卡片和卡组"
            else -> "从模板建卡，以后按名称查找"
        }
        if (!hint.isNullOrBlank()) Text(hint, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center, color = DockColors.Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (!composing) {
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                when {
                    card != null -> {
                        if (card.page != null && card.snapshot == null && card.rule == null && !card.phoneRoute) {
                            PaperActionTile(card.pinActionTitle, PaperArt.Clip, tile) { onPrompt(card.pinActionTitle) }
                        } else {
                            PaperActionTile("查看近况", PaperArt.Checklist, tile) { onPrompt("查看近况") }
                        }
                        PaperActionTile("卡片详情", PaperArt.Notes, tile) { onOpenCard(card.id) }
                    }
                    hasCards -> {
                        PaperActionTile("空间概览", PaperArt.Portfolio, tile) { onPrompt("空间概览") }
                        PaperActionTile("列出卡片", PaperArt.Deck, tile) { onPrompt("列出卡片") }
                    }
                    else -> PaperActionTile("从模板建卡", PaperArt.Deck, Modifier.widthIn(max = 202.dp), onClick = onBrowseTemplates)
                }
            }
        }
    }
}
