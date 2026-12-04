package com.life0423.carddock.ui

import com.wangzan101.mika.task.DockRoute
import org.junit.Assert.assertEquals
import org.junit.Test

/** 目录摘要使用真实回执的格式，并优先展示本次失败原因。 */
class RouteCatalogSummaryTest {
    private val route = DockRoute("clock", "试查系统时钟的标签", "", DockRoute.Phase.Ready,
        result = "**本次结果（包名 com.android.BBKClock，当前页标题为「世界时钟」）**")

    @Test fun pageTitleSummarizesClockResult() {
        assertEquals("当前标签 · 世界时钟", route.catalogSummary())
    }

    @Test fun failedRunShowsItsCauseBeforePreviousResult() {
        assertEquals("缺少可用模型", route.copy(phase = DockRoute.Phase.Failed,
            issue = "还没有能用的主模型:请在设置里添加一个支持工具调用的模型。").catalogSummary())
    }
}
