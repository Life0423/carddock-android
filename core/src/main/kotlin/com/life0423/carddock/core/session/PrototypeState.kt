package com.life0423.carddock.core.session

import com.life0423.carddock.core.model.CardAttachment
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition

/** 演示设备的四种观察。已经进入延时的那次读取用进入时的值，不受等待期间切换的影响。 */
enum class DemoScenario { NORMAL, NEEDS_USER, READ_FAILURE, WRONG_TARGET }

/**
 * 创建弹层里的一份草稿，还不是已保存的卡片。
 * 排队或运行中时，提示词和标题的修改会被丢掉。
 * 提示词一旦改动，模板和预览都会清掉，必须重新试运行才能保存。
 */
data class CreationDraft(
    val prompt: String = "",
    val title: String = "",
    val template: TemplateDefinition? = null,
    val phase: RunPhase = RunPhase.IDLE,
    val preview: CardSnapshot? = null,
    val message: String = "",
    val editingCardId: String? = null,
    val sourceKey: CloudCardKey? = null,
    val category: String? = null,
    val requiresPageReading: Boolean = false,
    val hasCustomTitle: Boolean = false,
    val needsModelApproval: Boolean = false,
)

/**
 * 界面收集到的整屏状态。loading 为真时控制器拒绝打开创建。刷新没有这道检查，加载中界面不画出卡片。
 * draft 非空表示创建弹层开着。notice 由界面显示一次后清掉，不是持久错误位。
 */
data class PrototypeState(
    val loading: Boolean = true,
    val cards: List<CardRecord> = emptyList(),
    val groups: List<CompareGroup> = emptyList(),
    val templates: List<TemplateDefinition> = emptyList(),
    val draft: CreationDraft? = null,
    val scenario: DemoScenario = DemoScenario.NORMAL,
    val notice: String? = null,
    /** 区分空空间和启动读取失败，后者不能触发配套资料清理。 */
    val collectionLoadFailed: Boolean = false,
)

/** 选中的桌面入口。只有从指定卡片开始建组时才带上原卡 ID，不能按包名猜测直达路线。 */
data class AppShortcut(val activity: String, val label: String, val cardId: String? = null)

/** 首张本机应用卡可以连同原有直达路线加入卡组。共享引用、组件和任务不作为应用入口。 */
fun CardRecord.groupAppPackage(): String? {
    if (cloud != null || page == null || rule != null || snapshot != null || phoneRoute) return null
    return page.route?.packageName ?: (page.controlActivity ?: page.embeddedActivity)?.substringBefore('/')
}

/** 推荐单卡和快速建组共用身份规则。同一入口保留第一张普通卡，已配路线和共享卡独立管理。 */
fun List<CardRecord>.plainAppEntries(): Map<String, CardRecord> = buildMap {
    for (card in this@plainAppEntries) {
        val page = card.page ?: continue
        val saved = page.controlActivity ?: continue
        // Android 可保存 pkg/.Main，选择器则返回 pkg/pkg.Main。仅统一查询键，不改写卡片。
        val component = if ("/." in saved) saved.replaceFirst("/.", "/${saved.substringBefore('/')}.") else saved
        if (card.cloud == null && page.route == null && component !in this) put(component, card)
    }
}

/** 只为普通页面卡组开放应用增补和调序。已取证的对比组、任务卡与手机路线沿用原流程。 */
fun CompareGroup.canEditApps(members: List<CardRecord>): Boolean =
    criterion.isBlank() && fields.isEmpty() && members.all {
        it.page != null && it.rule == null && it.snapshot == null && !it.phoneRoute
    }

/**
 * UI events are plain callbacks so previews and tests need no Android services.
 * 这些是普通函数，不含 Android 类型。必须和控制器跑在同一个串行调度器上。
 * 生产用 Dispatchers.Main.immediate。共用一个多线程调度器并不够，代际和重置标志没有多线程保护。
 */
data class PrototypeActions(
    val openCreator: (TemplateDefinition?) -> Unit,
    val closeCreator: () -> Unit,
    val changePrompt: (String) -> Unit,
    val changeTitle: (String) -> Unit,
    val trialDraft: () -> Unit,
    val saveDraft: () -> Unit,
    val refreshCard: (String) -> Unit,
    val cancelCard: (String) -> Unit,
    val resumeCard: (String) -> Unit,
    val deleteCard: (String) -> Unit,
    val changeScenario: (DemoScenario) -> Unit,
    /** 只有重置提交成功才交还被替换的卡片 ID，供界面清理关联资料。 */
    val resetDemo: (afterReset: (Set<String>) -> Unit) -> Unit,
    val dismissNotice: () -> Unit,
    val createGroup: (String, List<String>) -> Unit = { _, _ -> },
    val renameGroup: (String, String) -> Unit = { _, _ -> },
    val removeGroupMember: (String, String) -> Unit = { _, _ -> },
    val dissolveGroup: (String) -> Unit = {},
    val togglePin: (String) -> Unit = {},
    val addAttachment: (String, CardAttachment) -> Unit = { _, _ -> },
    val removeAttachment: (String, String) -> Unit = { _, _ -> },
    val setCategory: (String, String?) -> Unit = { _, _ -> },
    /** 封面保存成功后才能释放原组件。传 null 恢复默认封面。 */
    val saveCover: suspend (String, String?) -> Boolean = { _, _ -> false },
    val savePage: suspend (String, PageTarget) -> Boolean = { _, _ -> false },
    val changeRuleFieldLabel: (String, String) -> Unit = { _, _ -> },
    val editRule: (String) -> Unit = {},
    val openCloudRule: (TemplateDefinition, CloudCardKey, String?, String?) -> Unit = { _, _, _, _ -> },
    val saveCloudPage: suspend (String, PageTarget, CloudCardKey, String?, String?) -> Boolean = { _, _, _, _, _ -> false },
    val applyRule: (TemplateDefinition) -> Unit = {},
    val selectTemplate: (TemplateDefinition) -> Unit = {},
    val runWorkflowStep: suspend (String) -> Boolean = { false },
    val trialPreparedTemplate: (TemplateDefinition) -> Unit = {},
    val confirmTemplateMatch: (String) -> Unit = {},
    val renameCard: (String, String) -> Unit = { _, _ -> },
    val saveWidgetCard: suspend (String) -> String? = { null },
    val saveWidgetPage: suspend (String, PageTarget) -> String? = { _, _ -> null },
    val saveGuidedTask: suspend (String, String, String, RuleSpec, CardSnapshot, GuidedComparison) -> String? = { _, _, _, _, _, _ -> null },
    val setRefreshSchedule: (String, CardRefreshSchedule?) -> Unit = { _, _ -> },
    val markResultSeen: (String) -> Unit = {},
    val saveCompareGroup: suspend (sessionId: String, name: String, criterion: String, fields: List<CompareGroupField>,
                                   memberIds: List<String>, newCards: List<CardRecord>) -> String? = { _, _, _, _, _, _ -> null },
    val saveAppGroup: suspend (name: String, apps: List<AppShortcut>) -> String? = { _, _ -> null },
    val setAppCardRoute: suspend (String, PageRoute) -> Boolean = { _, _ -> false },
    val addGroupApps: suspend (groupId: String, apps: List<AppShortcut>) -> String? = { _, _ -> null },
    val reorderGroup: suspend (groupId: String, memberIds: List<String>) -> Boolean = { _, _ -> false },
)
