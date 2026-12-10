package com.life0423.carddock.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.ComparisonMetric
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanOrderTarget
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteActivity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 从每个有效读数打开对应快照，归属、时间和值均来自这张卡；缺值没有来源入口。 */
@Composable
internal fun ComparisonValue(card: CardRecord, metric: ComparisonMetric, modifier: Modifier = Modifier) {
    val snapshot = card.snapshot
    val value = metric.value(card)
    if (snapshot == null || value == null) {
        Text("未取得", modifier, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted.copy(alpha = 0.72f))
        return
    }
    val context = LocalContext.current
    var showing by rememberSaveable(card.id, metric.id) { mutableStateOf(false) }
    var unavailable by rememberSaveable(card.id, metric.id) { mutableStateOf(false) }
    Row(modifier.clickable(role = Role.Button, onClickLabel = "查看核验来源") {
        unavailable = false
        showing = true
    }.testTag("source_${card.id}_${metric.id}").padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "查看核验来源", Modifier.size(16.dp), tint = DockColors.Muted.copy(alpha = 0.7f))
    }
    if (!showing) return
    val rule = card.rule
    val savedOrder = rule?.takeIf { it.sourceId == MEITUAN_PACKAGE }?.let { MeituanOrderTarget.fromKey(it.targetKey) }
    val target = when (rule?.sourceId) {
        PAGE_FIELD_SOURCE -> Intent(context, PageRouteActivity::class.java).putExtra(PageRouteActivity.ROUTE,
            Json.encodeToString(Json.decodeFromString<PageFieldTarget>(rule.targetKey).route))
        MEITUAN_PACKAGE -> savedOrder?.openIntent() ?: context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE)
        FANQIE_PACKAGE -> context.packageManager.getLaunchIntentForPackage(FANQIE_PACKAGE)
        LUNCH_SOURCE -> context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE)
        CAINIAO_PACKAGE -> Intent(Intent.ACTION_VIEW, Uri.parse("guoguo://go/home_page")).setPackage(CAINIAO_PACKAGE)
        else -> null
    }
    val openLabel = if (target == null) null else when (rule?.sourceId) {
        PAGE_FIELD_SOURCE -> "打开字段所在页面"
        MEITUAN_PACKAGE -> if (savedOrder?.route.isNullOrEmpty()) "去美团核对" else "打开原订单"
        FANQIE_PACKAGE -> "打开番茄免费小说"
        LUNCH_SOURCE -> "去美团核对"
        else -> "打开菜鸟首页"
    }
    DockDialog(
        onDismissRequest = { showing = false },
        title = "核验来源",
        confirmText = "返回对比",
        dismissText = openLabel,
        onDismiss = if (target != null) {
            {
                try {
                    context.startActivity(target)
                } catch (_: ActivityNotFoundException) {
                    unavailable = true
                } catch (_: SecurityException) {
                    unavailable = true
                }
            }
        } else null,
        onConfirm = { showing = false },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            Text("${metric.label} · $value", style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
            Text(snapshot.sourceLabel, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            Text("核验于 ${formatTimestamp(snapshot.fetchedAt)}", style = MaterialTheme.typography.labelSmall, color = DockColors.Muted)
            if (unavailable) Text("设备无法打开来源应用。", style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
        }
    }
}
