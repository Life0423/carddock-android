package com.life0423.carddock.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.job.JobWorkItem
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.DockEntry
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val FIRE = "com.life0423.carddock.REFRESH_DUE_CARDS"

/** 只安排最近一次唤醒；同一时段到期的卡片共用一个系统闹钟。所有入口都在主线程。 */
object CardRefreshAlarms {
    private var armedAt: Long? = null

    internal fun sync(context: Context, cards: List<CardRecord>, space: LocalSpace) {
        reconcile(context, cards, space = space)
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(context, 0,
        Intent(context, CardRefreshReceiver::class.java).setAction(FIRE), PendingIntent.FLAG_IMMUTABLE)

    /** 只解除系统唤醒，保留原空间的到期账本。 */
    internal fun disarm(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context))
        armedAt = null
    }

    internal fun reconcile(context: Context, cards: List<CardRecord>, action: String? = null,
                           now: ZonedDateTime = ZonedDateTime.now(), completed: String? = null,
                           space: LocalSpace = LocalSpace.Original): Map<String, CardRefreshSchedule> {
        // 卡片文件决定哪些计划有效。这里只记已排时段，防止冷启动把迟到的闹钟推到明天。
        val ledger = space.preferences(context, "card_refresh_occurrences")
        val stale = ledger.all.keys.toMutableSet()
        val updates = ledger.edit()
        val due = mutableMapOf<String, CardRefreshSchedule>()
        val rebase = action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
        val timestamp = now.toInstant().toEpochMilli()
        var earliest: Long? = null
        for (card in cards) {
            val schedule = card.refreshSchedule ?: continue
            stale.remove(card.id)
            val key = "${schedule.hour}:${schedule.minute}/${schedule.days.sorted().joinToString(",")}@"
            val stored = ledger.getString(card.id, null)
            var next = stored?.takeIf { !rebase && it.startsWith(key) }?.removePrefix(key)?.toLongOrNull()
            if (action == FIRE && next != null && next <= timestamp) {
                if (card.id == completed) next = null // 延迟数天也只补一次。
                else due[card.id] = schedule
            }
            val at = next ?: schedule.nextAfter(now).toInstant().toEpochMilli()
            if (stored != "$key$at") updates.putString(card.id, "$key$at")
            earliest = minOf(at, earliest ?: at)
        }
        stale.forEach(updates::remove)
        updates.apply()

        if (due.isEmpty() && (action != null || earliest != armedAt || stale.isNotEmpty())) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val alarm = pending(context)
            if (earliest == null) alarms.cancel(alarm)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, earliest, alarm)
            armedAt = earliest
        }
        return due
    }
}

class CardRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val job = JobInfo.Builder(0x43445246, ComponentName(context, CardRefreshJob::class.java))
            .setOverrideDeadline(0).build()
        context.getSystemService(JobScheduler::class.java).enqueue(job, JobWorkItem(Intent(intent.action)))
    }
}

/** 读取可能比广播允许的时间更长，由系统后台作业持有生命周期。 */
class CardRefreshJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.Main).launch {
            val container = (application as CardDockApplication).container
            while (true) {
                val item = params.dequeueWork() ?: break
                val entry = container.entry.first { it !is DockEntry.Loading }
                if (entry is DockEntry.Ready) {
                    val active = entry.workspace
                    val controller = active.controller
                    // 切换空间即取消等待和检查，不可将旧闹钟结果写入新账号。
                    val refresh = active.scope.launch {
                        val ready = controller.state.first { !it.loading }
                        var due = CardRefreshAlarms.reconcile(this@CardRefreshJob, ready.cards, item.intent.action,
                            space = active.space)
                        while (due.isNotEmpty()) {
                            val (id, schedule) = due.entries.first()
                            controller.scheduledRefresh(id, schedule)
                            due = CardRefreshAlarms.reconcile(this@CardRefreshJob, controller.state.value.cards,
                                item.intent.action, completed = id, space = active.space)
                        }
                    }
                    try { refresh.join() } finally { refresh.cancel() }
                }
                params.completeWork(item)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
