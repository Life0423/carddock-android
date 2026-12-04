package com.life0423.carddock.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import com.life0423.carddock.CardDockApplication
import com.wangzan101.mika.core.remote.RemoteTaskService
import com.wangzan101.mika.core.replay.Route
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 从已复验的测试回执出发，检查发布后的返回目标与建卡列表。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PublishedRoutePickerTest {
    @get:Rule val compose = dockComposeRule()

    @Test fun publishReturnsToLibraryAndMakesTheRouteAvailableInSpace() {
        val app = compose.activity.application as CardDockApplication
        val store = DockRoutes(app)
        val draftId = store.saveGoal("查上海天气")
        store.saveGoal("尚未验证的出行草稿")
        val ready = store.get(draftId)!!.copy(phase = DockRoute.Phase.Ready, slots = listOf("上海"),
            route = Route("weather", "查{1}天气", 1, listOf("weather.app"), emptyMap(), emptyList(), lastUsedMs = 1))
        store.prefs.edit().putString(draftId, Json.encodeToString(ready)).commit()
        val published = mutableStateOf<String?>(null)
        val picker = mutableStateOf(false)
        val tasks = RemoteTaskService(app.remoteTasks.localTasks)
        compose.setContent {
            when {
                picker.value -> PhoneTools.PublishedTemplates { error("浏览路线不应创建卡片") }
                published.value != null -> PhoneTools.Library(published.value)
                else -> RouteScreen(tasks, draftId, "", {}, { templates, id -> if (templates) published.value = id })
            }
        }
        compose.onNodeWithText("保存路线模板").performClick()
        compose.waitUntil(10_000) { published.value == draftId }
        compose.onNodeWithText("查上海天气").assertIsDisplayed()
        assertTrue(store.get(draftId)!!.isTemplate)
        compose.runOnIdle { picker.value = true }
        compose.onNodeWithText("尚未验证的出行草稿").assertDoesNotExist()
        compose.onNodeWithText("个人路线").assertIsDisplayed()
        compose.onNodeWithText("查上海天气").assertIsDisplayed()
        assertFalse(store.all().any { it.isCard })
    }
}
