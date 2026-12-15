package com.life0423.carddock.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors

/** 场景图与真实图标并列，通用纸面则直接把图标印在中央。两种版式都保留原应用的识别信息。 */
internal data class AppCover(
    val art: PaperArt,
    val icon: ImageBitmap?,
    val ink: Color,
    val initial: String?,
) {
    val printed get() = art == PaperArt.Stamp || art == PaperArt.Clip || art == PaperArt.Tape
}

@Composable
internal fun rememberAppCover(card: CardRecord, includeIcon: Boolean = true): AppCover = rememberAppCover(
    card.paperKey, card.title, card.page?.route?.targetLabel, card.page?.route?.appName ?: card.page?.widget?.appName,
    includeIcon = includeIcon, templateArt = card.templateArt,
)

/** 新建确认页还没有 CardRecord，通过相同的入口和标题即可得到保存后的卡面。 */
@Composable
internal fun rememberAppCover(key: String?, title: String, target: String? = null, appName: String? = null,
    includeIcon: Boolean = true, templateArt: PaperArt? = null): AppCover {
    val source = rememberPaperSource(key, includeIcon)
    return remember(key, title, target, appName, source, templateArt) {
        val pkg = key?.substringBefore('/')
        val scene = templateArt ?: sceneForCard(title, target, pkg, appName ?: source?.name,
            source?.category ?: ApplicationInfo.CATEGORY_UNDEFINED)
        val art = scene ?: stationeryFor(pkg ?: title)
        val ink = source?.pigment ?: art.ink
        val letter = if (key != null && source == null) null else title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "◇"
        AppCover(art, source?.icon, ink, letter)
    }
}

/** 暖白或墨色纸从文字一侧向插画逐渐染色，正文不直接使用来源图标的颜色。 */
@Composable
internal fun Modifier.paperWash(ink: Color): Modifier {
    val base = DockColors.Surface
    val strength = if (DockColors.isDark) .21f else .19f
    return drawWithCache {
        val wash = Brush.linearGradient(
            colors = listOf(base, lerp(base, ink, .04f), lerp(base, ink, strength)),
            start = Offset(size.width * .12f, size.height),
            end = Offset(size.width, size.height * .08f),
        )
        onDrawBehind { drawRect(wash) }
    }
}

/** 纸面上的图标仍用来源原色。空白纸的中心略有差异，预留纸夹与胶带的位置。 */
@Composable
internal fun AppCoverPicture(cover: AppCover, modifier: Modifier) {
    if (!cover.printed) {
        PaperPicture(cover.art, modifier)
        return
    }
    if (cover.icon == null && cover.initial == null) {
        PaperPlaceholder(modifier)
        return
    }
    val angle = when (cover.art) {
        PaperArt.Stamp -> -11f
        PaperArt.Clip -> 6f
        else -> -5f
    }
    Box(modifier.graphicsLayer { rotationZ = angle }, contentAlignment = Alignment.Center) {
        PaperPicture(cover.art, Modifier.fillMaxSize())
        val icon = cover.icon
        val seal = Modifier.fillMaxSize(.44f).graphicsLayer {
            when (cover.art) {
                PaperArt.Clip -> { translationX = -.06f * size.width; translationY = .055f * size.height }
                PaperArt.Tape -> translationY = -.07f * size.height
                else -> translationY = -.024f * size.height
            }
        }
        if (icon != null) {
            Image(icon, null, seal.clip(RoundedCornerShape(25)).testTag("paper_imprint"))
        } else if (cover.initial != null) {
            val paper = lerp(cover.ink, Color.White, .52f)
            Box(seal.background(paper, RoundedCornerShape(25)).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Text(cover.initial, color = Color(0xFF322B26), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }
}

/** 图标已印在便签上时不再重复放一个小图标。 */
@Composable
private fun SourceMark(cover: AppCover, size: Dp) {
    if (!cover.printed) Box(Modifier.size(size)) {
        cover.icon?.let { Image(it, null, Modifier.fillMaxSize().clip(RoundedCornerShape(26))) }
    }
}

/** 卡册与组内只显示缩略图，不复制可交互组件。个人图片优先且不会被新插画盖住。 */
@Composable
internal fun CardPortrait(card: CardRecord, cover: AppCover, modifier: Modifier) {
    val photo = rememberCover(card.coverUri, maxSide = 640)
    if (photo != null) {
        Image(photo, null, modifier.clip(RoundedCornerShape(18)).testTag("paper_photo")
            .applyViewportCrop(LocalViewportCrops.current?.get(card.id)), contentScale = ContentScale.Crop)
    } else {
        AppCoverPicture(cover, modifier)
    }
}

/** 小组件标题和纸面标题共用相同的命名规则。 */
@Composable
internal fun AppCoverLabels(title: String, subtitle: String?, wide: Boolean, modifier: Modifier = Modifier,
    neighbor: CardRecord? = null, dot: CardDot? = null, summary: Boolean = false) {
    val type = MaterialTheme.typography
    val heading = (if (wide) type.titleLarge else type.titleMedium).copy(fontWeight = FontWeight.SemiBold)
    val gap = 3.dp
    // 只在双列时按另一张卡的实际字形和行数补齐高度。短标题成对时无需预留第二行。
    val aligned = if (neighbor == null) modifier else {
        val measurer = rememberTextMeasurer()
        modifier.layout { measurable, constraints ->
            val own = measurable.measure(constraints)
            val width = constraints.copy(minWidth = 0, minHeight = 0)
            val titleHeight = measurer.measure(neighbor.spaceTitle, heading, maxLines = 2,
                overflow = TextOverflow.Ellipsis, constraints = width).size.height
            val detailHeight = neighbor.routeSubtitle?.let {
                gap.roundToPx() + measurer.measure(it, type.bodySmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, constraints = width).size.height
            } ?: 0
            val height = constraints.constrainHeight(maxOf(own.height, titleHeight + detailHeight))
            layout(own.width, height) { own.placeRelative(0, 0) }
        }
    }
    Column(aligned, verticalArrangement = Arrangement.spacedBy(gap)) {
        FaceTitle(title, heading, dot)
        if (subtitle != null) Text(subtitle, style = type.bodySmall,
            color = if (summary) DockColors.Text else DockColors.Muted,
            maxLines = if (summary) 1 else 2, overflow = TextOverflow.Ellipsis)
    }
}

/** 首页的宽卡、双列卡和确认预览共享标题、主图和来源色。图片与标题分区，字号变化时不互相覆盖。 */
@Composable
internal fun AppCoverFace(
    cover: AppCover,
    title: String,
    subtitle: String?,
    wide: Boolean,
    neighbor: CardRecord? = null,
    photo: ImageBitmap? = null,
    photoCrop: ViewportCrop? = null,
    dot: CardDot? = null,
    summary: Boolean = false,
) {
    val face = Modifier.fillMaxWidth().paperWash(cover.ink)
    if (photo != null) {
        // 双列照片与纸艺留出相同的标题位置，来源图标在照片上保留一圈浅色衬底。
        Column(face) {
            Box(Modifier.fillMaxWidth().height(if (wide) 156.dp else 96.dp)) {
                // 只在照片内部恢复框选，不移动角标、标题或触摸区域。
                Image(photo, null, Modifier.matchParentSize().clipToBounds().testTag("paper_photo")
                    .applyViewportCrop(photoCrop), contentScale = ContentScale.Crop)
                cover.icon?.let {
                    Image(it, null, Modifier.padding(start = 11.dp, top = 10.dp).size(32.dp)
                        .clip(RoundedCornerShape(28)).background(Color.White).padding(2.dp).clip(RoundedCornerShape(26)))
                }
            }
            AppCoverLabels(title, subtitle, wide,
                Modifier.padding(start = 14.dp, end = 12.dp, top = if (wide) 10.dp else 4.dp, bottom = 13.dp), neighbor, dot, summary)
        }
        return
    }
    if (wide) {
        Row(face.padding(start = 18.dp, end = 9.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                SourceMark(cover, 32.dp)
                AppCoverLabels(title, subtitle, wide, dot = dot, summary = summary)
            }
            AppCoverPicture(cover, Modifier.size(114.dp))
        }
    } else {
        Column(face.padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 13.dp)) {
            Box(Modifier.fillMaxWidth().height(92.dp)) {
                Box(Modifier.align(Alignment.TopStart).padding(top = 6.dp)) { SourceMark(cover, 27.dp) }
                AppCoverPicture(cover, Modifier.align(if (cover.printed) Alignment.Center else Alignment.CenterEnd)
                    .fillMaxHeight().aspectRatio(1f))
            }
            AppCoverLabels(title, subtitle, wide, neighbor = neighbor, dot = dot, summary = summary)
        }
    }
}
