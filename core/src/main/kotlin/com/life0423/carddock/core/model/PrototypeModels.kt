package com.life0423.carddock.core.model

import com.life0423.carddock.core.rule.RuleSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** 三种内置演示。编译器按这个分流，不是用户可扩展的分类。 */
@Serializable
enum class TemplateKind { EXPRESS, DELIVERY, TRAVEL, READING, PAGE, SHOPPING }

/** 模板的展示用途；同一运行类型可以输出账单、日程或文件等不同内容。 */
@Serializable
enum class TemplateCategory { PARCEL, FOOD, BILL, PRICE, BOOK, TRAVEL, FILE, CALENDAR, PAGE }

/** 普通模板沿用运行类型的默认图标，专项模板可在定义处指定更准确的用途。 */
fun TemplateKind.defaultCategory(): TemplateCategory = when (this) {
    TemplateKind.EXPRESS -> TemplateCategory.PARCEL
    TemplateKind.DELIVERY -> TemplateCategory.FOOD
    TemplateKind.TRAVEL -> TemplateCategory.TRAVEL
    TemplateKind.READING -> TemplateCategory.BOOK
    TemplateKind.SHOPPING -> TemplateCategory.PRICE
    TemplateKind.PAGE -> TemplateCategory.PAGE
}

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
    /** dev v1 原始记录只留本机；没有可移植规则时，这张卡仍可查看旧快照。 */
    val legacyDev: JsonObject? = null,
    /** id 同时是手机端保存的路线卡 UUID；规则和原始回执仍由手机服务持有。 */
    val phoneRoute: Boolean = false,
    /** 手机服务确认此路线可按卡片参数在后台只读重走。 */
    val phoneWorkflowAllowed: Boolean = false,
    val phoneTone: String = "默认",
    /** 自动生成的路线标题，用于在采用新定义时保留用户手动设置的名称。 */
    val phoneDefaultTitle: String? = null,
)

@Serializable
data class CloudCardKey(val scope: String, val id: String)

/** 页面可由分享链接或已复验的应用导航抵达。旧链接卡沿用原有序列化字段。 */
@Serializable
data class PageTarget(val url: String?, val verifiedAt: Long, val route: PageRoute? = null)

/** 只保存用户明确选定的入口名称与目标标识，不保存屏幕、坐标或用户输入。 */
@Serializable
data class PageRoute(
    val packageName: String,
    val appName: String,
    val steps: List<PageNavigationStep>,
    val targetLabel: String,
    val windowTitle: String? = null,
    val secondLabel: String? = null,
    val targetIsHeading: Boolean = false,
) {
    /** 子页和入口常有同名文字；核对录制时一起确认的窗口标题或第二项页面标识。 */
    fun matches(title: String?, labels: Set<String>, headings: Set<String> = emptySet()): Boolean =
        targetLabel in (if (targetIsHeading) headings else labels) &&
            (windowTitle == null || windowTitle == title || title == appName && windowTitle in headings) &&
            (secondLabel == null || secondLabel in labels)
}

/** 点击以入口文字定位；滚动以列表内当时可见的文字及方向定位。 */
@Serializable
data class PageNavigationStep(val label: String, val scrollForward: Boolean? = null, val windowTitle: String? = null)

/** 一条可试运行的演示模板。examplePrompt 只负责预填，编译器仍按用户最终输入分流，不按模板 id。 */
@Serializable
data class TemplateDefinition(
    val id: String,
    val title: String,
    val description: String,
    val kind: TemplateKind,
    val examplePrompt: String,
    val rule: RuleSpec,
    val catalogCategory: TemplateCategory = kind.defaultCategory(),
)
