package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.Composable
import com.life0423.carddock.ai.CompareMember
import com.life0423.carddock.ai.ComparePlan
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.agent.TaskState
import com.wangzan101.mika.core.record.RunEvent
import com.wangzan101.mika.core.verify.DockFieldWatch
import com.wangzan101.mika.record.RunStore
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import com.wangzan101.mika.task.DockSourceHint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

/** 每张成员卡有自己的一次隔离查询。不会在 Mika 空间保存另一张独立任务卡或重用上个成员的回执。 */
internal object ComparePhoneTrial {
    const val available = true

    fun start(context: Context, plan: ComparePlan, member: CompareMember, pkg: String, appName: String): String {
        val goal = """只读核对「${member.subject}」，来源是 $appName（$pkg）。本次对比口径：${plan.criterion}
            |仅取以下共同字段：${plan.fields.joinToString("、") { it.name }}。只在上述应用导航，不下单、不支付、不修改数据。
            |用 phone_query 查询当前对象的原始控件，优先查询对象及含字段名和值的节点，核对对象归属。未看到的字段留空。""".trimMargin()
        return DockRoutes(context).trial(goal, isolated = true, handoff = DockSourceHint(pkg, appName, member.subject, "", comparison = true))
    }

    @Composable fun progress(id: String): CompareTrialProgress {
        val row = rememberedRoutes().firstOrNull { it.id == id }
        return CompareTrialProgress(row?.busy == true, row?.stopping == true, row?.issue.orEmpty())
    }

    fun receipt(context: Context, id: String) = context.openTaskDetail(id, "返回对比会话", id)

    suspend fun stop(context: Context, id: String) = withContext(Dispatchers.IO) { DockRoutes(context).stop(id) }

    suspend fun finish(context: Context, id: String, plan: ComparePlan, member: CompareMember): List<CompareReading>? = withContext(Dispatchers.IO) {
        val row = DockRoutes(context).get(id) ?: return@withContext null
        if (row.phase in setOf(DockRoute.Phase.Stopped, DockRoute.Phase.Failed)) return@withContext null
        val hint = row.handoff?.takeIf { it.subject == member.subject && it.comparison } ?: return@withContext null
        val task = (context.applicationContext as MikaApp).remoteTasks.localTasks.get(row.taskId)
        val run = task?.runId?.takeIf { task.state is TaskState.Succeeded } ?: return@withContext null
        compareTrialReadings(plan, member, hint.pkg, hint.appName, RunStore(context).events(run))
    }

    suspend fun discard(context: Context, id: String) = withContext(Dispatchers.IO) { DockRoutes(context).remove(id) }
}

/** 仅核对本次 phone_query 真实回执的来源包、对象与字段。模型回复、样本、上一张卡与界面推算不参与取值。 */
internal fun compareTrialReadings(plan: ComparePlan, member: CompareMember, pkg: String, app: String,
                                  events: List<RunEvent>): List<CompareReading>? {
    val queries = events.filterIsInstance<RunEvent.ToolResult>().filter { it.tool == "phone_query" }
    val values = plan.fields.mapNotNull { field ->
        val watch = DockFieldWatch(member.subject, field.name, chapter = false)
        val matched = queries.mapNotNull { event ->
            watch.read(listOf(event), pkg)?.let { value -> CompareReading(field.name, value, pkg, app, member.subject, event.atMs) }
        }
        // 同一轮里出现互相冲突的原值，不自行挑一个。
        matched.lastOrNull()?.takeIf { matched.all { read -> read.value == it.value } }
    }
    if (values.isNotEmpty()) return values
    // 空列表也会替换旧数据，因此需要一份真实、完整且含本对象的查询。没有回执或取消保留旧值。
    val title = Regex("""^(?:《${Regex.escape(member.subject)}》|${Regex.escape(member.subject)})(?:$|[\s，,、|·：:])""")
    val sawSubject = queries.any { event ->
        val p = try { Json.parseToJsonElement(event.resultJson) as? JsonObject } catch (_: SerializationException) { null }
        p?.get("ok") == JsonPrimitive(true) && p["currentApp"] == JsonPrimitive(pkg) && p["truncated"] == JsonPrimitive(false) &&
            (p["matches"] as? JsonArray)?.filterIsInstance<JsonObject>()?.any { node ->
                node["windowPackage"] == JsonPrimitive(pkg) && (title.containsMatchIn((node["name"] as? JsonPrimitive)?.content.orEmpty()) ||
                    (node["parents"] as? JsonArray)?.lastOrNull() in setOf(JsonPrimitive(member.subject), JsonPrimitive("《${member.subject}》")))
            } == true
    }
    return if (sawSubject) emptyList() else null
}
