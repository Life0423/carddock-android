package com.life0423.carddock.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.cainiaoEmptyTemplate
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.session.CreationDraft
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.defaultLunch
import com.life0423.carddock.platform.fanqieShelf
import com.life0423.carddock.platform.lunchTemplate
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TemplateReadinessTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val container by lazy { (ui.activity.application as CardDockApplication).container }
    private val controller get() = container.controller
    private val widgets get() = container.coverWidgets

    @org.junit.Before fun openSpace() = ui.awaitGuestSpace()

    /** 用实际控制器处理首页和文件导入两条入口，选择模板后由草稿驱动界面更新。 */
    private fun showCreator(imported: TemplateDefinition? = null) {
        ui.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !controller.state.value.loading
        }
        if (imported != null) ui.runOnUiThread { controller.actions.openCreator(imported) }
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockTheme {
                    val state = controller.state.collectAsState().value
                    val draft = state.draft
                    if (draft == null) StarterTemplates(state.templates, {}, controller.actions.openCreator)
                    else CreatorSheet(draft, state.templates, controller.actions)
                }
            }
        }
    }

    private fun installPickupWithWidget() {
        val packages = shadowOf(ui.activity.packageManager)
        val launcher = ComponentName(CAINIAO_PACKAGE, "Launcher")
        packages.addActivityIfNotPresent(launcher)
        packages.addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(CAINIAO_PACKAGE, "$CAINIAO_PACKAGE.NewLogisticsWidgetSmall")
            widgetCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        }
        shadowOf(widgets.manager).addInstalledProvidersForProfile(android.os.Process.myUserHandle(), info)
    }

    @Test fun absentLunchOffersExamplesWithoutRunningOrReplacingItUntilPicked() {
        val lunch = lunchTemplate(defaultLunch)
        val demo = TemplateCatalog.templates.first()
        showCreator(lunch)
        ui.onNodeWithText("请先安装美团，再试运行。").assertIsDisplayed()
        ui.onNodeWithText("去美团选菜单").assertDoesNotExist()
        ui.onNodeWithText("选好菜单后点「读取此页」").assertDoesNotExist()
        ui.onNodeWithTag("creator_trial").assertTextContains("检查并试运行").performClick()
        ui.onNodeWithText("请先安装美团，再试运行午餐模板。").assertIsDisplayed()
        ui.onNodeWithTag("missing_examples").performClick()
        ui.onNodeWithText("仅使用演示数据，不会读取你的应用。").assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭模板选择").performClick()
        ui.runOnIdle {
            assertEquals(lunch, controller.state.value.draft?.template)
            assertEquals(RunPhase.NEEDS_USER, controller.state.value.draft?.phase)
        }
        ui.onNodeWithTag("missing_examples").performClick()
        ui.onNodeWithText(demo.title).performClick()
        ui.onNodeWithText("模拟设备 · 演示数据").assertIsDisplayed()
        ui.onNodeWithTag("missing_examples").assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(demo, controller.state.value.draft?.template)
            assertEquals(RunPhase.IDLE, controller.state.value.draft?.phase)
            assertTrue(controller.state.value.cards.isEmpty())
        }
    }

    /** 安装前不要求读页，返回后即使新增组件也应继续明细试运行。 */
    @Test fun pickupWarnsBeforeTrialAndRechecksOnResume() {
        showCreator()
        ui.onNodeWithText("需安装菜鸟").assertIsDisplayed()
        ui.onNodeWithTag("first_template_cainiao-summary").performClick()
        val install = ui.onNodeWithText("请先安装菜鸟，再试运行。")
        install.assertIsDisplayed()
        ui.onNodeWithTag("missing_examples").assertIsDisplayed()
        ui.runOnIdle { assertEquals(RunPhase.IDLE, controller.state.value.draft?.phase) }
        ui.onNodeWithTag("creator_trial").performClick()
        install.assertIsDisplayed()
        ui.onNodeWithText("打开无障碍设置").assertDoesNotExist()
        ui.runOnIdle { assertEquals(RunPhase.NEEDS_USER, controller.state.value.draft?.phase) }

        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        installPickupWithWidget()
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        install.assertDoesNotExist()
        ui.onNodeWithTag("missing_examples").assertDoesNotExist()
        ui.onNodeWithText("读取明细").assertIsSelected()
        ui.onNodeWithText("添加物流组件到卡坞").assertDoesNotExist()
        ui.onNodeWithText("菜鸟已安装，登录状态未核验").assertIsDisplayed()
        ui.onNodeWithTag("creator_save").assertDoesNotExist()
        ui.onNodeWithTag("creator_trial").assertIsEnabled().performClick()
        ui.onNodeWithText("打开无障碍设置").assertIsDisplayed()
        ui.onNodeWithText("物流组件").performClick()
        ui.onNodeWithText("添加物流组件到卡坞").assertIsDisplayed()
        ui.onNodeWithText("读取明细").performClick()
        ui.onNodeWithText("打开无障碍设置").assertIsDisplayed()
    }

    /** 同 ID 同名的导入规则不读取件明细，必须真正点选内置模板后才能改走组件。 */
    @Test fun choosingBuiltInPickupReplacesImportedRuleAndRestoresWidget() {
        val original = cainiaoSummaryTemplate
        val countsOnly = original.rule.copy(steps = original.rule.steps.filterNot {
            it is RuleStep.ReadField && it.outputKey == "details"
        })
        val imported = SkillFile.import(SkillFile.export(original.title, countsOnly).byteInputStream(), listOf(original))
        assertEquals(original.id, imported.id)
        assertNotEquals(original.rule, imported.rule)
        installPickupWithWidget()
        showCreator(imported)
        ui.runOnIdle { assertEquals(imported, controller.state.value.draft?.template) }
        ui.onNodeWithTag("creator_trial").assertIsEnabled()
        ui.onNodeWithText("物流组件").assertDoesNotExist()
        ui.onNodeWithTag("creator_templates").assertTextContains(imported.title).performClick()
        ui.onNode(hasText(original.title) and hasText("菜鸟")).performScrollTo().performClick()
        ui.onNodeWithText("物流组件").assertIsSelected()
        ui.onNodeWithText("添加物流组件到卡坞").assertIsDisplayed()
        ui.runOnIdle {
            val draft = requireNotNull(controller.state.value.draft)
            assertEquals(original, draft.template)
            assertEquals(original.title, draft.title)
            assertEquals(original.examplePrompt, draft.prompt)
            assertTrue(widgets.ids.isEmpty())
        }
    }

    /** “全部”里订单和路线紧邻演示卡。每张图都要落在自己的卡内，且标题基线和卡高对齐。 */
    @Test fun mixedCatalogKeepsTheSameIllustrationAndTitleLayoutAcrossSources() {
        ui.setContent {
            CardDockTheme {
                PaperIllustrations {
                    TemplatesScreen(emptyList(), TemplateCatalog.templates, {}, {}, onRoute = { _, _ -> })
                }
            }
        }
        val subjects = listOf(
            Triple("meituan", "美团外卖订单", "Order"),
            Triple("directions", "出行路线", "Map"),
            Triple("express-pickup", "待取快递", "Pickup"),
            Triple("delivery-status", "外卖进度", "Courier"),
            Triple("travel-overview", "出行安排", "Train"),
        )
        fun bounds(tag: String) = ui.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val order = bounds("use_template_meituan")
        val titleOffset = ui.onNodeWithText("美团外卖订单", useUnmergedTree = true).getUnclippedBoundsInRoot().top - order.top
        for ((id, title, art) in subjects) {
            val tag = "use_template_$id"
            val card = bounds(tag)
            assertEquals(title, order.bottom - order.top, card.bottom - card.top)
            val text = ui.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals(title, titleOffset, text.top - card.top)
            val picture = hasTestTag("paper_art_$art") and hasAnyAncestor(hasTestTag(tag))
            ui.waitUntil(5_000) { ui.onAllNodes(picture, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(picture, useUnmergedTree = true).assertIsDisplayed().assertHeightIsEqualTo(71.dp)
        }
        ui.onAllNodesWithText("演示").assertCountEquals(3)
    }

    @Test fun catalogSeparatesRealSourcesFromDemoWithoutBlockingSelection() {
        val demo = TemplateCatalog.templates.first()
        val templates = listOf(cainiaoEmptyTemplate, fanqieShelf, lunchTemplate(defaultLunch), demo)
        val selected = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                CardDockTheme {
                    PaperIllustrations {
                        TemplatesScreen(emptyList(), templates, { selected += it.id }, { selected += "order" })
                    }
                }
            }
        }
        ui.onNodeWithText("需安装菜鸟").assertIsDisplayed()
        ui.onNodeWithText("未找到番茄小说").assertIsDisplayed()
        ui.onAllNodesWithText("需安装美团").assertCountEquals(2)
        ui.onNodeWithText("演示").assertIsDisplayed()
        for (art in listOf(PaperArt.Order, PaperArt.Pickup)) {
            val picture = hasTestTag("paper_art_${art.name}")
            ui.waitUntil(5_000) { ui.onAllNodes(picture, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(picture, useUnmergedTree = true).assertIsDisplayed().assertHeightIsEqualTo(54.dp)
        }
        ui.onNodeWithText(fanqieShelf.title).performClick()
        ui.onNodeWithText("美团外卖订单").performClick()
        ui.onNodeWithText(demo.title).performClick()
        assertEquals(listOf(fanqieShelf.id, "order", demo.id), selected)
    }

    @Test fun visibleMeituanWithoutLauncherDoesNotImplyLunchOrOrderReadiness() {
        val packages = ui.activity.packageManager
        shadowOf(packages).addActivityIfNotPresent(ComponentName(MEITUAN_PACKAGE, "OrderDetail"))
        val readiness = TemplateReadiness(packages)
        assertEquals("未找到美团入口", readiness.source(LUNCH_SOURCE)?.caption)
        assertEquals("未找到美团入口", readiness.source(MEITUAN_PACKAGE, manualOrder = true)?.caption)
        assertEquals("美团已安装，登录状态未核验", readiness.source(MEITUAN_PACKAGE)?.notice)
        assertNull(readiness.source(TemplateCatalog.templates.first().rule.sourceId))
        assertNull(readiness.source("example.other"))
    }

    /** 规则文件保留内置 ID，标题和实际规则仍须走试运行。大字号也检查文字排版结果。 */
    @Test fun reselectingAnEditedDemoRestoresTheOriginalFields() {
        val original = TemplateCatalog.templates.first { it.id == "express-pickup" }
        val modified = original.copy(rule = original.rule.copy(steps = original.rule.steps.filterNot { it is RuleStep.ReadField }))
        assertNotEquals(modified.rule, original.rule)
        showCreator(modified)
        ui.onNodeWithTag("creator_templates").performClick()
        ui.onNode(hasText(original.title) and hasClickAction() and !hasTestTag("creator_templates")).performScrollTo().performClick()
        ui.runOnIdle { assertEquals(original, controller.state.value.draft?.template) }
    }

    @Test fun importedPickupKeepsItsRuleAndFullTitleAtLargeFont() {
        val original = cainiaoSummaryTemplate
        val title = "下班前核对学校东门驿站和宿舍楼下的全部待取包裹"
        val imported = SkillFile.import(SkillFile.export(title, original.rule).byteInputStream(), listOf(original))
        val draft = CreationDraft(prompt = imported.examplePrompt, template = imported)
        assertEquals(original.id, imported.id)
        assertFalse(draft.canOfferLogisticsWidget)
        assertTrue(CreationDraft(template = original).canOfferLogisticsWidget)
        assertFalse(CreationDraft(template = original, editingCardId = "saved").canOfferLogisticsWidget)
        assertFalse(CreationDraft(template = original, sourceKey = CloudCardKey("shared", "pickup")).canOfferLogisticsWidget)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                CardDockTheme { CreatorSheet(draft, listOf(original), UiFixture.actions(mutableListOf())) }
            }
        }
        for (text in listOf(title, "请先安装菜鸟，再试运行。")) {
            ui.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
                    val results = mutableListOf<TextLayoutResult>()
                    assertTrue(getLayout(results))
                    val layout = results.single()
                    assertFalse("$text · ${layout.size} · ${layout.lineCount} 行 · ${layout.layoutInput.constraints}" +
                        " · 宽溢出=${layout.didOverflowWidth} · 高溢出=${layout.didOverflowHeight}", layout.hasVisualOverflow)
                    assertFalse((0 until layout.lineCount).any { layout.isLineEllipsized(it) })
                }
        }
        ui.onNodeWithTag("creator_trial").assertIsDisplayed()
        ui.onNodeWithTag("creator_templates").performClick()
        ui.onNodeWithText("需安装菜鸟").assertIsDisplayed()
    }
}
