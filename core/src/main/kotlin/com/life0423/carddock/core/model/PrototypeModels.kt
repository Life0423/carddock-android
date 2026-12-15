package com.life0423.carddock.core.model

import com.life0423.carddock.core.rule.RuleSpec
import kotlinx.serialization.Serializable

/** 三种内置演示。编译器按这个分流，不是用户可扩展的分类。 */
@Serializable
enum class TemplateKind { EXPRESS, DELIVERY, TRAVEL, READING, PAGE }

/** 规则读出的一项。key 是 outputKey，label 给界面。引擎写入时会去掉 value 的首尾空白。 */
@Serializable
data class FieldValue(
    val key: String,
    val label: String,
    val value: String,
)

/**
 * Only verified results become snapshots; a failed refresh must retain the previous one.
 * 失败、取消、接管和中断都不换这份快照，只有引擎成功才由会话替换。sourceLabel 缺省即演示数据来源。
 */
@Serializable
data class CardSnapshot(
    val fields: List<FieldValue>,
    val fetchedAt: Long,
    val sourceLabel: String = "模拟设备 · 演示数据",
    /** 助手跟踪任务的本次实测值，不含首次建立基准、与上次相同等轮次文案。 */
    val observedValue: String? = null,
)

/**
 * 运行阶段。QUEUED 与 RUNNING 是进行中；进程还在时通常有活协程。
 * 启动恢复，以及读回内容不等于本次提交的失败对账，会把没有活协程的 QUEUED、RUNNING、NEEDS_USER 收成 INTERRUPTED。
 * 读回恰好等于本次提交时原样发布，不走这步收敛，没有活协程的 NEEDS_USER 也会留下。
 * NEEDS_USER 表示设备读取已经返回，取消不能只依赖仍在表里的 job。
 * INTERRUPTED 不是引擎的返回值。
 */
@Serializable
enum class RunPhase {
    IDLE,
    QUEUED,
    RUNNING,
    NEEDS_USER,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    INTERRUPTED,
}

/**
 * 最近一次运行。协调器新建排队记录时 endedAt 为空，推进到运行中时也不填。
 * 成功、接管、取消由协调器写 endedAt。创建保存把试运行收成卡片时也会写。
 * 失败由协调器或集合的内存收尾写。中断由集合在装回磁盘时写。
 */
@Serializable
data class RunInfo(
    val id: String,
    val phase: RunPhase,
    val message: String = "",
    val currentStep: Int = 0,
    val totalSteps: Int = 0,
    val startedAt: Long = 0,
    val endedAt: Long? = null,
    // 只用于当前接管页。冷启动时未完成的运行会变成已中断，不能把上次连接状态带到新进程。
    @kotlinx.serialization.Transient val requiresPageService: Boolean = false,
)

/** 卡片的持久化形态。snapshot 为空表示还没有核验通过的结果。run 是最近一次尝试，可以没有。 */
@Serializable
data class CardRecord(
    val id: String,
    val title: String,
    val kind: TemplateKind? = null,
    val rule: RuleSpec? = null,
    val snapshot: CardSnapshot? = null,
    val run: RunInfo? = null,
    val originalPrompt: String = "",
    val page: PageTarget? = null,
    val pinOrder: Int? = null,
    val coverUri: String? = null,
    val attachments: List<CardAttachment> = emptyList(),
    val category: String? = null,
    val cloud: CloudCardKey? = null,
    /** 卡片 ID 同时引用手机助手的独立路线实例。 */
    val phoneRoute: Boolean = false,
    val phoneDefaultTitle: String? = null,
    val refreshSchedule: CardRefreshSchedule? = null,
    val refreshPendingAt: Long? = null,
    val guidedComparison: GuidedComparison? = null,
    val comparisonReadings: List<ComparisonFieldReading> = emptyList(),
    val comparisonExpectedObject: String? = null,
    /** 只有尚未获得读取条件的定时任务可以补查，失败或被取消的任务不能靠解锁重启。 */
    val refreshDeferred: Boolean = false,
    /** 仅核验值发生变化才置位。时间、进度和通知都不算新结果。 */
    val unreadResult: Boolean = false,
) {
    val comparisonSourcePackage: String? get() = comparisonReadings.firstOrNull()?.packageName

    /** 对比相同查询的实际字段。忽略随轮次变化的比较说明和展示标签。 */
    internal fun unreadAfter(next: CardSnapshot?): Boolean {
        if (next == null || snapshot == null) return false
        if (next == snapshot) return unreadResult
        fun values(data: CardSnapshot) = data.fields.filterNot { it.key == "comparison" || it.key == "reviewSummary" }
            .associate { it.key to it.value }
        val before = values(snapshot)
        val after = values(next)
        if (before["target"] != after["target"]) return false
        if (unreadResult) return true
        // 旧版助手卡首次补齐结构化读数时没有可靠的比较基准。
        if (snapshot.observedValue != null || next.observedValue != null) {
            return snapshot.observedValue != null && next.observedValue != null && snapshot.observedValue != next.observedValue
        }
        return before != after
    }
}

@Serializable
data class CloudCardKey(val scope: String, val id: String)

/** 系统组件只保存来源信息，系统分配的绑定 ID 由本机宿主管理。 */
@Serializable
data class WidgetPage(val packageName: String, val className: String, val appName: String)

@Serializable
data class PageTarget(val url: String?, val verifiedAt: Long, val route: PageRoute? = null, val widget: WidgetPage? = null,
                      val embeddedActivity: String? = null, val controlActivity: String? = null)

/** 只保存用户明确选定的入口名称与目标标识，不保存屏幕、坐标或用户输入。 */
@Serializable
data class PageRoute(
    val packageName: String,
    val appName: String,
    val steps: List<PageNavigationStep>,
    val targetLabel: String,
    val windowTitle: String? = null,
    val secondLabel: String? = null,
    val targetIsTab: Boolean = false,
) {
    /** 子页和入口常有同名文字；核对录制时一起确认的窗口标题或第二项页面标识。 */
    fun matches(title: String?, labels: Set<String>, headings: Set<String> = emptySet(), tabs: Map<String, Boolean> = emptyMap()): Boolean =
        (if (targetIsTab) tabs[targetLabel] == true else targetLabel in labels) && (windowTitle == null || windowTitle == title || title == appName && windowTitle in headings) &&
            (secondLabel == null || if (targetIsTab) secondLabel in tabs else secondLabel in labels)
}

/** 点击以入口文字定位；滚动以列表内当时可见的文字及方向定位。 */
@Serializable
data class PageNavigationStep(val label: String, val scrollForward: Boolean? = null, val windowTitle: String? = null,
                              val isTab: Boolean = false)

/** 一条可试运行的演示模板。examplePrompt 只负责预填，编译器仍按用户最终输入分流，不按模板 id。 */
@Serializable
data class TemplateDefinition(
    val id: String,
    val title: String,
    val description: String,
    val kind: TemplateKind,
    val examplePrompt: String,
    val rule: RuleSpec,
)
