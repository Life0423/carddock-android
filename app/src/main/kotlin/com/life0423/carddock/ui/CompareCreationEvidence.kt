package com.life0423.carddock.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.ComparePlan
import com.life0423.carddock.ai.CompareMember
import com.life0423.carddock.platform.routes.PageComparison
import com.life0423.carddock.platform.routes.PageRouteActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal typealias CompareReading = com.life0423.carddock.core.model.ComparisonFieldReading
internal data class CompareTrialProgress(val running: Boolean, val stopping: Boolean, val detail: String)

/** 只有确认计划后才由会话显示。手动逐项选实际原文，自动方式仅使用当前成员独立回执。 */
@Composable
internal fun CompareMemberEvidence(plan: ComparePlan, member: CompareMember, readings: List<CompareReading>,
                                   onRead: (List<CompareReading>) -> Unit, trialId: String?, onTrial: (String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val apps = remember {
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(context.packageManager).toString() }
            .distinctBy { it.first }.sortedBy { it.second }
    }
    var pkg by rememberSaveable(member) { mutableStateOf(readings.firstOrNull()?.packageName ?: apps.singleOrNull {
        it.first == member.appName || it.second == member.appName
    }?.first) }
    val bound = readings.firstOrNull()
    val app = apps.find { it.first == (bound?.packageName ?: pkg) }
    var choose by rememberSaveable(member) { mutableStateOf(false) }
    var search by rememberSaveable(member) { mutableStateOf("") }
    var notice by rememberSaveable(member) { mutableStateOf<String?>(null) }
    val effectiveMember = bound?.let { member.copy(subject = it.objectLabel) } ?: member
    fun accept(observed: List<CompareReading>, expectedPkg: String?) {
        if (observed.isEmpty()) {
            onRead(emptyList())
            notice = "本轮没有可核实的字段，已将这张卡的各项标为未读取。"
            return
        }
        val first = observed.first()
        if (first.packageName != expectedPkg || bound?.let { first.objectLabel != it.objectLabel || first.packageName != it.packageName } == true ||
            observed.any { it.packageName != first.packageName || it.objectLabel != first.objectLabel || plan.fields.none { f -> f.name == it.field } }) {
            notice = "返回的数据与这张卡的来源或对象不一致，未替换读数。"
        } else {
            onRead(observed)
            notice = "已取得 ${observed.size} 项现场读数。"
        }
    }
    val manual = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val json = result.data?.getStringExtra(PageRouteActivity.COMPARE_RESULT)
            val data = try { json?.let { Json.decodeFromString<PageComparison>(it) } }
                catch (_: SerializationException) { null }
            if (data == null) notice = "无法解析本次回执，没有更新读数。"
            else if (data.packageName != app?.first || bound != null && data.objectLabel != bound.objectLabel)
                notice = "来源或对象与这张卡不一致，没有更新读数。"
            else accept(data.readings, data.packageName)
        } else notice = "本次带路未完成，没有更新读数。"
    }
    val progress = trialId?.let { ComparePhoneTrial.progress(it) }
    LaunchedEffect(trialId, progress?.running) {
        if (trialId != null && progress?.running == false) {
            try {
                val data = ComparePhoneTrial.finish(context, trialId, plan, effectiveMember)
                if (data == null) notice = progress.detail.takeIf { it.isNotBlank() }?.let { "$it 本次没有更新读数。" }
                    ?: "本次没有取得完整的来源回执，没有更新读数。"
                else accept(data, bound?.packageName ?: pkg ?: data.firstOrNull()?.packageName)
                ComparePhoneTrial.discard(context, trialId)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = "无法读取本轮试查回执，没有更新读数。" }
            onTrial(null)
        }
    }
    if (choose) AlertDialog(onDismissRequest = { choose = false }, title = { Text("选择「${member.title}」的来源应用") },
        text = {
            Column {
                OutlinedTextField(search, { search = it }, label = { Text("搜索已安装应用") }, singleLine = true)
                val visible = apps.filter { it.second.contains(search.trim(), true) || it.first.equals(search.trim(), true) }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    if (visible.isEmpty()) item { Text("没有匹配的已安装应用", Modifier.padding(12.dp)) }
                    items(visible, key = { it.first }) { candidate ->
                        TextButton(onClick = { pkg = candidate.first; choose = false; notice = null }) { Text(candidate.second) }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { choose = false }) { Text("返回") } })
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (progress?.running == true) {
            Text(if (progress.stopping) "正在停止试查" else "助手正在查找这张卡的字段")
            Row {
                TextButton(onClick = { ComparePhoneTrial.receipt(context, trialId) }) { Text("查看试查") }
                TextButton(enabled = !progress.stopping, onClick = { scope.launch {
                    try { ComparePhoneTrial.stop(context, trialId) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { notice = e.localizedMessage ?: "停止失败，请重试。" }
                } }) { Text("停止试查") }
            }
        } else if (trialId == null) {
            if (bound == null) TextButton(onClick = { search = ""; choose = true }) { Text(app?.let { "来源 · ${it.second}" } ?: "选择来源应用") }
            if (app != null) {
                OutlinedButton(onClick = {
                    notice = null
                    manual.launch(Intent(context, PageRouteActivity::class.java)
                        .putExtra(Intent.EXTRA_PACKAGE_NAME, app.first).putExtra(Intent.EXTRA_TITLE, app.second)
                        .putExtra(PageRouteActivity.TASK_HANDOFF, true).putExtra(PageRouteActivity.TASK_SUBJECT, effectiveMember.subject)
                        .putStringArrayListExtra(PageRouteActivity.COMPARE_FIELDS, ArrayList(plan.fields.map { it.name })))
                }) { Text("我来带路") }
                if (ComparePhoneTrial.available) {
                    OutlinedButton(onClick = {
                        notice = null
                        // 与 Mika 自身入口相同，先登记后台回执并马上绑定，离开此会话不丢失停止入口。
                        try { onTrial(ComparePhoneTrial.start(context, plan, effectiveMember, app.first, app.second)) }
                        catch (e: Exception) { notice = e.localizedMessage ?: "无法启动手机助手。" }
                    }) { Text("让助手查找") }
                    Text("查找时，此来源的页面可能发给手机助手配置的模型。", style = MaterialTheme.typography.bodySmall)
                }
            } else if (bound != null) Text("当前设备找不到先前读取的来源应用。")
        }
        notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
