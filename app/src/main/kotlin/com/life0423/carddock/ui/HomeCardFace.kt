package com.life0423.carddock.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.LAUNCHER_SOURCE
import com.life0423.carddock.R
import com.life0423.carddock.REMINDER_SOURCE
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.demo.DELIVERY_SOURCE
import com.life0423.carddock.demo.EXPRESS_SOURCE
import com.life0423.carddock.demo.TRAVEL_SOURCE
import com.life0423.carddock.platform.APPLE_STORE
import com.life0423.carddock.platform.CAINIAO_EMPTY_TARGET
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.PRICE_RANK
import com.life0423.carddock.ui.theme.DockColors

/** 首页单卡与看板共用内容封面；compact 用于只占半张看板宽度的拼图。 */
@Composable
internal fun HomeCardFace(card: CardRecord, compact: Boolean = false) {
    val rule = card.rule
    val fields = card.snapshot?.fields
    val photo = if (card.coverUri == null) lunchPhotoUrl(rule, fields) else null
    val bitmap = if (photo != null) rememberLunchPhoto(photo) else rememberCover(card.coverUri)
    if (bitmap != null) {
        Image(bitmap, if (photo == null) "卡片封面" else "首选餐品的美团图片",
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        return
    }

    val source = rule?.sourceId ?: card.page?.route?.packageName
    val displayFamily = card.appleDisplayFamily()
    val picture = when (source) {
        EXPRESS_SOURCE -> R.drawable.demo_parcels to "演示包裹"
        DELIVERY_SOURCE -> R.drawable.demo_meal to "演示餐品"
        TRAVEL_SOURCE -> R.drawable.demo_canal to "演示行程"
        APPLE_STORE -> if (displayFamily == "Studio Display")
            R.drawable.studio_display_family to "Studio Display 系列实拍示意，Seasider53 摄于 2024 年，CC BY 4.0" else null
        else -> null
    }
    if (picture != null) {
        Image(painterResource(picture.first), picture.second, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        return
    }

    val illustration = when (source) {
        CAINIAO_PACKAGE -> if (rule?.targetKey == CAINIAO_EMPTY_TARGET) TemplateCover.Empty else TemplateCover.Parcels
        LUNCH_SOURCE -> TemplateCover.Lunch
        MEITUAN_PACKAGE -> TemplateCover.Order
        FANQIE_PACKAGE -> TemplateCover.Books
        else -> null
    }
    if (illustration != null) {
        Box(Modifier.fillMaxSize().background(illustration.paper)) {
            TemplateIllustration(illustration, Modifier.align(if (compact) Alignment.Center else Alignment.BottomEnd)
                .fillMaxHeight(if (compact) .88f else .80f).aspectRatio(1f).padding(4.dp))
            if (!compact) Text(illustration.source, Modifier.padding(12.dp), color = illustration.ink,
                fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        return
    }

    val label = when (source) {
        APPLE_STORE -> if (displayFamily == "Studio Display XDR") "XDR" else "Apple"
        REMINDER_SOURCE -> "提醒"
        LAUNCHER_SOURCE -> "应用"
        else -> card.page?.route?.appName ?: card.page?.url?.let { Uri.parse(it).host?.removePrefix("www.") }
            ?: card.category ?: when (card.kind) {
                TemplateKind.EXPRESS -> "快递"
                TemplateKind.DELIVERY -> "外卖"
                TemplateKind.TRAVEL -> "出行"
                TemplateKind.READING -> "阅读"
                TemplateKind.SHOPPING -> "选购"
                TemplateKind.PAGE -> "页面"
                null -> if (card.phoneRoute) "手机路线" else "资料"
            }
    }
    val ink = when (card.phoneTone) {
        "海蓝" -> DockColors.Blue
        "琥珀" -> DockColors.Amber
        else -> card.kind.accent()
    }
    Box(Modifier.fillMaxSize().background(DockColors.Surface).drawBehind {
        drawRect(ink.copy(alpha = .09f))
        val center = Offset(size.width * .96f, size.height * .1f)
        for (radius in listOf(.38f, .66f, .94f)) {
            drawCircle(ink.copy(alpha = .12f), size.height * radius, center, style = Stroke(1.dp.toPx()))
        }
    }, contentAlignment = Alignment.BottomStart) {
        Text(label, Modifier.padding(if (compact) 6.dp else 12.dp), color = ink,
            fontSize = if (compact) 17.sp else 23.sp, lineHeight = if (compact) 21.sp else 27.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** 从官网快照的配置或榜首识别系列。用户可改卡名，也可在规则中改输出键。 */
private fun CardRecord.appleDisplayFamily(): String? {
    val appleRule = rule?.takeIf { it.sourceId == APPLE_STORE } ?: return null
    val ranked = appleRule.targetKey == PRICE_RANK
    val field = if (ranked) "ranking" else "variant"
    val key = appleRule.steps.filterIsInstance<RuleStep.ReadField>().firstOrNull { it.sourceField == field }?.outputKey
    val value = snapshot?.fields?.firstOrNull { it.key == key }?.value ?: return null
    val parts = value.substringBefore('\n').split(" · ")
    return parts.getOrNull(if (ranked) 1 else 0)
}
