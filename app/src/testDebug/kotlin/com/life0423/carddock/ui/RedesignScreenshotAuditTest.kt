package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.CreationDraft
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * 重构版视觉验收与核心新能力测试：
 * - 验证 ViewportCrop 裁切比例归档（宽卡/方卡）与 GPU 逆矩阵可用性；
 * - 真实渲染并抓取浅色空间、深色 OLED 空间、底部建卡面板、模板页与我的页实景截图。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class RedesignScreenshotAuditTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun showcaseState() = UiFixture.state(TemplateCatalog.templates).copy(
        cards = listOf(
            UiFixture.card.copy(
                id = "hero-parcel",
                title = "待取快递",
                kind = TemplateKind.EXPRESS,
                pinOrder = 0,
                snapshot = CardSnapshot(
                    fields = listOf(
                        FieldValue("pickup_code", "取件码", "A3-6281"),
                        FieldValue("station", "驿站", "南门菜鸟驿站"),
                        FieldValue("count", "包裹", "2 件待取"),
                    ),
                    fetchedAt = 1_765_100_000_000L,
                    sourceLabel = "菜鸟驿站",
                ),
            ),
            CardRecord(
                id = "clock-ctrl",
                title = "Clock",
                page = PageTarget(null, 1_765_099_000_000L, controlActivity = "com.android.deskclock/.DeskClock"),
            ),
            UiFixture.card.copy(
                id = "lunch-meal",
                title = "午饭外卖",
                kind = TemplateKind.DELIVERY,
                pinOrder = null,
                snapshot = CardSnapshot(
                    fields = listOf(
                        FieldValue("eta", "配送进度", "距你 380m"),
                        FieldValue("meal", "餐品", "照烧鸡排滑蛋饭"),
                    ),
                    fetchedAt = 1_765_099_500_000L,
                    sourceLabel = "美团外卖",
                ),
            ),
            CardRecord(
                id = "files-ctrl",
                title = "Files · 下载",
                page = PageTarget(null, 1_765_098_000_000L, controlActivity = "com.google.android.documentsui/.files.FilesActivity"),
            ),
        ),
        groups = emptyList(),
    )

    @Test
    fun viewportCropClassifiesWideVsSquareAndProducesInvertibleMatrix() {
        assertTrue(ViewportCrop.WIDE_2_1.prefersWideCard)
        assertFalse(ViewportCrop.SQUARE_1_1.prefersWideCard)
        val matrix = ViewportCrop.WIDE_2_1.toTextureMatrix(400f, 700f)
        val inverse = android.graphics.Matrix()
        assertTrue(matrix.invert(inverse))

        var applied: ViewportCrop? = ViewportCrop.SQUARE_1_1
        compose.setContent {
            CardDockTheme(darkTheme = false) {
                LiveCropEditorOverlay(
                    initialCrop = ViewportCrop.WIDE_2_1,
                    onCancel = {},
                    onApply = { applied = it },
                ) {
                    Box(Modifier.fillMaxSize().background(Color(0xFFF6F6F4)))
                }
            }
        }
        compose.onNodeWithTag("live_crop_editor").assertIsDisplayed()
        compose.onNodeWithText("拖动四角框选首页展示区 · 点击卡片随时看全页").assertIsDisplayed()
        compose.captureScreen("redesign_10_crop_editor")
        compose.onNodeWithText("恢复全图").performClick()
        assertNull(applied)
    }

    @Test
    fun captureRedesignedLightDarkAndCoreScreens() {
        val state = showcaseState()
        val actions = UiFixture.actions(mutableListOf())
        compose.setContent { CardDockApp(state, actions, darkThemeOverride = false) }
        compose.captureScreen("redesign_01_space_light")

        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithTag("create_card").assertIsDisplayed()
        compose.captureScreen("redesign_07_create_sheet")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithTag("tab_assistant").performClick()
        compose.captureScreen("redesign_04_assistant")

        compose.onNodeWithTag("tab_templates").performClick()
        compose.captureScreen("redesign_05_templates")

        compose.onNodeWithTag("tab_profile").performClick()
        compose.captureScreen("redesign_06_profile")
    }

    @Test
    fun captureRedesignedEmptySpaceAndWebDetailAndDialogs() {
        val actions = UiFixture.actions(mutableListOf())
        val emptyState = UiFixture.state(TemplateCatalog.templates).copy(cards = emptyList(), groups = emptyList())
        compose.setContent { CardDockApp(emptyState, actions, darkThemeOverride = false) }
        compose.captureScreen("redesign_03_space_empty")
    }

    @Test
    fun captureWebCardDetailAndWebPreviewDialog() {
        val webCard = CardRecord(
            id = "web-example",
            title = "example.com",
            page = PageTarget("https://example.com", 1_765_100_000_000L),
        )
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = listOf(webCard), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf()), darkThemeOverride = false) }
        compose.onNodeWithTag("preview_web-example").performClick()
        compose.onNodeWithTag("details_web-example").performClick()
        compose.onNodeWithTag("open_live_page").assertIsDisplayed()
        compose.captureScreen("redesign_08_web_detail")
    }

    @Test
    fun captureWebPageDialogWithBottomActionButtons() {
        compose.setContent {
            CardDockTheme(darkTheme = false) {
                WebPageDialog(
                    title = "example.com",
                    url = "https://example.com",
                    onUsePage = {},
                    onExternal = {},
                    onClose = {},
                )
            }
        }
        compose.onNodeWithText("系统打开原链接").assertIsDisplayed()
        compose.onNodeWithText("使用此页").assertIsDisplayed()
        compose.captureScreen("redesign_09_web_dialog")
    }

    @Test
    fun captureCreatorPreviewSheet() {
        val sampleDraft = CreationDraft(
            template = TemplateCatalog.templates.first(),
            prompt = "查看今天待取快递",
            title = "演示任务卡",
            phase = RunPhase.SUCCEEDED,
            preview = CardSnapshot(
                fields = listOf(
                    FieldValue("code", "取件码", "A3-6281"),
                    FieldValue("station", "取件点", "东门菜鸟驿站"),
                ),
                fetchedAt = 1_765_100_000_000L,
                sourceLabel = "模拟设备 · 演示数据",
            ),
        )
        compose.setContent {
            CardDockTheme(darkTheme = false) {
                CreatorSheet(
                    draft = sampleDraft,
                    templates = TemplateCatalog.templates,
                    actions = UiFixture.actions(mutableListOf()),
                )
            }
        }
        compose.onNodeWithText("保存到空间").assertIsDisplayed()
        compose.captureScreen("redesign_11_creator_preview")
    }

    @Test
    fun captureRedesignedDarkSpaceScreen() {
        val state = showcaseState()
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf()), darkThemeOverride = true) }
        assertNotNull(compose.onNodeWithTag("preview_hero-parcel"))
        compose.captureScreen("redesign_02_space_dark")
    }
}
