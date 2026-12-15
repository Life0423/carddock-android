package com.life0423.carddock.platform

import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.readScheduledPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** 用虚拟时间驱动真实订单轮询逻辑，不启动美团，也不依赖设备授权。 */
@OptIn(ExperimentalCoroutinesApi::class)
class MeituanDeviceGatewayTest {
    private val order = MeituanOrderTarget.parse("", "1234567890123456")!!
    private val verified = MeituanPage.Verified(mapOf("status" to "订单已完成"))

    @Test fun visibleOnlyNeverConfirmsAChangedFrameOrRetriesLoginOrWrongOrder() = runTest {
        assertTrue((readVisibleOrder(order) { MeituanPage.HOME } as DeviceResponse.NeedsUser).waitingForPage)
        assertFalse((readVisibleOrder(order) { MeituanPage.NEEDS_LOGIN } as DeviceResponse.NeedsUser).waitingForPage)
        assertTrue(readVisibleOrder(order) { MeituanPage.WRONG_ORDER } is DeviceResponse.Failed)
        var reads = 0
        val switched = readVisibleOrder(order) { if (reads++ == 0) verified else MeituanPage.OPENING_AD }
        assertTrue((switched as DeviceResponse.NeedsUser).waitingForPage)
        assertTrue(readVisibleOrder(order) { verified } is DeviceResponse.Ready)
        assertEquals(500L, testScheduler.currentTime)
    }

    @Test fun delayedDetailsCanFinishWithinOneWindowButOnlyWhileVisible() = runTest {
        var reads = 0
        val result = readScheduledPage({ true }) {
            readVisibleOrder(order) {
                reads++
                if (testScheduler.currentTime < 1000) MeituanPage.WAITING else verified
            }
        }
        assertTrue(result is DeviceResponse.Ready)
        assertEquals(4, reads) // 两次加载中，随后同一订单连续两帧通过。
        reads = 0
        val switched = readScheduledPage({ reads == 0 }) { reads++; readVisibleOrder(order) { MeituanPage.WAITING } }
        assertTrue((switched as DeviceResponse.NeedsUser).waitingForPage)
        assertEquals(1, reads)
        reads = 0
        val wrong = readScheduledPage({ true }) { reads++; readVisibleOrder(order) { MeituanPage.WRONG_ORDER } }
        assertTrue(wrong is DeviceResponse.Failed)
        assertEquals(1, reads)
        reads = 0
        readScheduledPage({ true }) { reads++; readVisibleOrder(order) { MeituanPage.WAITING } }
        assertEquals(3, reads)
    }

    @Test fun waitsForJumpAndAdThenAllowsAFullMinuteToFindTheOrder() = runTest {
        val page = awaitMeituanOrder(false, { fail("手动打开不能重发路由") }) { expand ->
            assertFalse(expand)
            when {
                testScheduler.currentTime < 12_000 -> MeituanPage.NEEDS_JUMP_APPROVAL
                testScheduler.currentTime < 18_000 -> MeituanPage.OPENING_AD
                testScheduler.currentTime < 76_000 -> MeituanPage.HOME
                else -> verified
            }
        }
        assertEquals(verified, page)
        val result = page!!.orderResponse(order) as DeviceResponse.Ready
        assertEquals(MEITUAN_PACKAGE, result.snapshot.sourceId)
        assertEquals(order.key, result.snapshot.targetKey)
        assertEquals(76_250L, testScheduler.currentTime)
    }

    @Test fun blockedLaunchHasABoundedAndSpecificHandoff() = runTest {
        for ((reason, text) in listOf(
            MeituanPage.NEEDS_JUMP_APPROVAL to "跨应用跳转",
            MeituanPage.OPENING_AD to "广告",
            MeituanPage.OUTSIDE to "前台页面",
        )) {
            val start = testScheduler.currentTime
            val page = awaitMeituanOrder(true, { fail("跳转中不重发") }) { expand ->
                assertFalse(expand)
                reason
            }
            assertEquals(30_000L, testScheduler.currentTime - start)
            val result = page!!.orderResponse(order) as DeviceResponse.NeedsUser
            assertTrue(result.message.contains(text))
        }
    }

    @Test fun ignoresOneOldFrameAndDoesNotKeepAStaleWrongOrderError() = runTest {
        val frames = ArrayDeque(listOf(verified, MeituanPage.WRONG_ORDER, MeituanPage.OPENING_AD))
        val page = awaitMeituanOrder(true, { fail() }) { frames.removeFirstOrNull() ?: MeituanPage.WAITING }
        assertEquals(MeituanPage.WAITING, page)
        val result = page!!.orderResponse(order) as DeviceResponse.NeedsUser
        assertTrue(result.message.contains("订单信息"))
        assertTrue(MeituanPage.WRONG_ORDER.orderResponse(order) is DeviceResponse.Failed)
    }

    @Test fun assistedRouteRetriesOnceAndNeverReusesAFrameBeforeAnInterruption() = runTest {
        var retries = 0
        var reads = 0
        val page = awaitMeituanOrder(true, { retries++ }) { expand ->
            when (++reads) {
                in 1..18 -> MeituanPage.HOME
                19 -> {
                    assertTrue(expand)
                    MeituanPage.EXPANDED
                }
                21 -> MeituanPage.NEEDS_JUMP_APPROVAL
                else -> {
                    assertFalse(expand)
                    verified
                }
            }
        }
        assertEquals(1, retries)
        assertEquals(23, reads)
        assertEquals(verified, page)
    }

    @Test fun loginConsentAndDisconnectionStopTheReadImmediately() = runTest {
        for (reason in listOf(MeituanPage.NEEDS_LOGIN, MeituanPage.NEEDS_USER, null)) {
            var reads = 0
            val page = awaitMeituanOrder(true, { fail() }) {
                reads++
                reason
            }
            assertEquals(reason, page)
            assertEquals(1, reads)
            if (reason != null) assertTrue(reason.orderResponse(order) is DeviceResponse.NeedsUser)
        }
    }
}
