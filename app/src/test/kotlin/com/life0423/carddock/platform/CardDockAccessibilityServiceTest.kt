package com.life0423.carddock.platform

import android.app.Application
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAccessibilityService

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [CurrentWindowShadow::class])
class CardDockAccessibilityServiceTest {
    @Test fun feedbackInterruptionKeepsConnectionButUnbindClearsIt() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val service = controller.get()
        CardDockAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        service.onInterrupt()
        assertSame(service, CardDockAccessibilityService.instance)
        service.onUnbind(Intent())
        assertNull(CardDockAccessibilityService.instance)
        controller.destroy()
    }

    @Test fun destructionClearsConnection() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        CardDockAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(controller.get())
        controller.destroy()
        assertNull(CardDockAccessibilityService.instance)
    }

    @Test fun actualSourceFieldsRequirePickupDetailsAndConsistentCount() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        fun pickupWindow() = node().also { root ->
            listOf("取包裹", "待取2件快递", "取件驿站：测试站", "取件码：T-12-34").forEach {
                shadowOf(root).addChild(node(description = it))
            }
        }
        CurrentWindowShadow.root = pickupWindow()
        val basic = controller.get().observe()!!
        assertTrue(basic.codes.isEmpty() && basic.stations.isEmpty())
        CurrentWindowShadow.root = pickupWindow()
        val page = controller.get().observe(true)!!
        assertEquals(CainiaoPage.PENDING, classifyCainiaoPage(page))
        assertEquals(setOf(2), page.counts)
        assertEquals(setOf("测试站"), page.stations)
        assertEquals(setOf("T-12-34"), page.codes)
        assertEquals(CainiaoPage.UNKNOWN, classifyCainiaoPage(page.copy(labels = page.labels + "暂无待取包裹")))
        assertEquals(CainiaoPage.AUTH, classifyCainiaoPage(page.copy(password = true)))
        controller.destroy()
        CurrentWindowShadow.root = null
    }

    @Test fun descriptionOnlyAnchorsAreReadFromActualNodes() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val root = node()
        shadowOf(root).addChild(node(description = "取包裹"))
        shadowOf(root).addChild(node(description = "暂无待取包裹"))
        CurrentWindowShadow.root = root
        val observed = controller.get().observe()!!
        assertEquals(setOf("取包裹", "暂无待取包裹"), observed.labels)
        assertEquals(CainiaoPage.EMPTY, classifyCainiaoPage(observed))
        controller.destroy()
        CurrentWindowShadow.root = null
    }

    @Test fun hiddenPasswordAndForeignNodesDoNotContributeLabels() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val root = node()
        shadowOf(root).addChild(node(description = "暂无待取包裹").apply { isVisibleToUser = false })
        shadowOf(root).addChild(node(description = "取包裹").apply { packageName = "other.app" })
        val password = node(description = "取包裹").apply { isPassword = true }
        shadowOf(password).addChild(node(description = "暂无待取包裹"))
        shadowOf(root).addChild(password)
        shadowOf(root).addChild(node(description = "普通私人页面正文"))
        CurrentWindowShadow.root = root
        val observed = controller.get().observe()!!
        assertTrue(observed.labels.isEmpty())
        assertTrue(observed.password)
        assertEquals(CainiaoPage.AUTH, classifyCainiaoPage(observed))
        controller.destroy()
        CurrentWindowShadow.root = null
    }

    @Test fun meituanMatchesOnlyTheVisibleNumberInsideTheCompletedOrder() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val service = controller.get()
        val expected = "1234567890123456"

        fun orderPage(number: String, numberInDetail: Boolean, status: String): AccessibilityNodeInfo {
            val root = node().apply { packageName = MEITUAN_PACKAGE }
            fun add(parent: AccessibilityNodeInfo, label: String? = null, id: String? = null) =
                node(description = label).apply {
                    packageName = MEITUAN_PACKAGE
                    viewIdResourceName = id?.let { "$MEITUAN_PACKAGE:id/$it" }
                    shadowOf(parent).addChild(this)
                }
            val detail = add(root, id = "ifs")
            val header = add(detail, id = "r19")
            add(header, status)
            add(header, "预计12:30送达")
            add(header, "骑手距您 1.5 公里")
            add(root, "预计13:30送达")
            val info = add(if (numberInDetail) detail else root)
            add(info, "订单信息")
            val row = add(info)
            add(row, "订单号码")
            add(row, number)
            return root
        }

        try {
            CurrentWindowShadow.root = orderPage("1234 5678 9012 3456", true, "订单已完成")
            assertEquals(MeituanPage.Verified(mapOf("status" to "订单已完成")), service.inspectMeituanPage(expected, allowExpansion = false))
            CurrentWindowShadow.root = orderPage("9876543210987654", true, "订单已完成")
            assertEquals(MeituanPage.WRONG_ORDER, service.inspectMeituanPage(expected, allowExpansion = false))
            CurrentWindowShadow.root = orderPage(expected, false, "订单已完成")
            assertEquals(MeituanPage.WAITING, service.inspectMeituanPage(expected, allowExpansion = false))
            CurrentWindowShadow.root = orderPage(expected, true, "配送中")
            assertEquals(MeituanPage.WAITING, service.inspectMeituanPage(expected, allowExpansion = false))
            CurrentWindowShadow.root = orderPage(expected, true, "配送中")
            assertEquals(MeituanPage.Verified(mapOf("status" to "配送中", "arrival" to "预计12:30送达", "distance" to "骑手距您 1.5 公里")),
                service.inspectMeituanPage(expected, allowExpansion = false, delivery = true))
            CurrentWindowShadow.root = orderPage(expected, true, "配送中")
            assertEquals(MeituanPage.WRONG_ORDER, service.inspectMeituanPage("999999999999999", allowExpansion = false, delivery = true))
            CurrentWindowShadow.root = node().apply { packageName = "com.vivo.appfilter" }
            assertEquals(MeituanPage.NEEDS_JUMP_APPROVAL, service.inspectMeituanPage(expected, allowExpansion = true))
        } finally {
            CurrentWindowShadow.root = null
            controller.destroy()
        }
    }

    @Test fun meituanTargetRestrictsTheIntentToTheConfiguredRouteAndApp() {
        val route = "1234567890123456789"
        val number = "1234567890123456"
        val target = MeituanOrderTarget.parse(route, "1234 5678 9012 3456")!!
        val intent = MeituanOrderTarget.fromKey(target.key)!!.openIntent()!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(MEITUAN_PACKAGE, intent.`package`)
        assertEquals(setOf("oid"), intent.data!!.queryParameterNames)
        assertEquals(route, intent.data!!.getQueryParameter("oid"))
        assertEquals(number, target.orderNumber)
        assertNull(MeituanOrderTarget.parse("$route&other=1", number))
        val manual = MeituanOrderTarget.parse("", number, delivery = true)!!
        assertNull(manual.openIntent())
        assertEquals(number, MeituanOrderTarget.fromKey(manual.key)!!.orderNumber)
        assertTrue(MeituanOrderTarget.fromKey(manual.key)!!.delivery)
    }

    @Test fun meituan1271StructuredDetailMatchesAndRejectsWrongOrderOrListPage() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val service = controller.get()
        val expected = "1234567890123456"

        fun add(parent: AccessibilityNodeInfo, label: String? = null, id: String? = null) =
            node(description = label).apply {
                packageName = MEITUAN_PACKAGE
                viewIdResourceName = id?.let { "$MEITUAN_PACKAGE:id/$it" }
                shadowOf(parent).addChild(this)
            }

        fun detail1271(number: String?, status: String, extraStatus: String? = null): AccessibilityNodeInfo {
            val root = node().apply { packageName = MEITUAN_PACKAGE }
            val content = add(root, id = "hin").let { add(it, id = "t4") }.let { add(it, id = "f_o") }
            val header = add(content, id = "h2r")
            val titleBox = add(header, id = "dt1")
            add(titleBox, status)
            if (status == "配送中") {
                add(header, "预计18:20送达")
                add(header, "骑手距您 800m")
            }
            if (extraStatus != null) add(content, extraStatus)
            // 详情底部无关的商家距离不应串读成骑手距离。
            add(content, "距您 3.2 公里")
            val infoSection = add(content)
            add(infoSection, "订单信息")
            if (number != null) {
                val numberRow = add(infoSection)
                add(numberRow, "订单号码")
                add(numberRow, number)
            }
            return root
        }

        try {
            // 复用 maindev 中的 12.71.202 节点样例，订单号码为测试值。
            CurrentWindowShadow.root = detail1271("1234 5678 9012 3456", "订单已完成")
            assertEquals(MeituanPage.Verified(mapOf("status" to "订单已完成")), service.inspectMeituanPage(expected, allowExpansion = false))

            // 错单返回 WRONG_ORDER。
            CurrentWindowShadow.root = detail1271("9876 5432 1098 7654", "订单已完成")
            assertEquals(MeituanPage.WRONG_ORDER, service.inspectMeituanPage(expected, allowExpansion = false))

            // 未展开订单信息（缺少订单号码）返回 WAITING。
            CurrentWindowShadow.root = detail1271(null, "订单已完成")
            assertEquals(MeituanPage.WAITING, service.inspectMeituanPage(expected, allowExpansion = false))

            // 存在多个订单状态（如列表页或多单并列）拒绝识别，返回 WAITING。
            CurrentWindowShadow.root = detail1271("1234567890123456", "订单已完成", extraStatus = "订单已完成")
            assertEquals(MeituanPage.WAITING, service.inspectMeituanPage(expected, allowExpansion = false))
            CurrentWindowShadow.root = detail1271(expected, "订单已完成", extraStatus = "配送中")
            assertEquals(MeituanPage.WAITING, service.inspectMeituanPage(expected, allowExpansion = false))
            CurrentWindowShadow.root = detail1271(expected, "订单已完成").also { add(it, "全部订单") }
            assertEquals(MeituanPage.WAITING, service.inspectMeituanPage(expected, allowExpansion = false))

            // dev 的详情样例中，独立列表与状态头并列。普通的并列页面不能共用这一例外。
            for (listId in listOf("kr1", "other")) {
                val root = node().apply { packageName = MEITUAN_PACKAGE }
                val detail = add(root, id = "ii7").apply { isVisibleToUser = false }
                val header = add(detail, id = "sur").apply { isVisibleToUser = false }
                add(header, "订单已完成")
                val info = add(add(detail, id = listId))
                add(info, "订单信息")
                add(add(info), "订单号码：$expected")
                CurrentWindowShadow.root = root
                val result = service.inspectMeituanPage(expected, allowExpansion = false)
                if (listId == "kr1") assertEquals(MeituanPage.Verified(mapOf("status" to "订单已完成")), result)
                else assertEquals(MeituanPage.WAITING, result)
            }

            // 配送中状态正确读取头部 ETA 与骑手距离。
            CurrentWindowShadow.root = detail1271("1234567890123456", "配送中")
            assertEquals(
                MeituanPage.Verified(mapOf("status" to "配送中", "arrival" to "预计18:20送达", "distance" to "骑手距您 800m")),
                service.inspectMeituanPage(expected, allowExpansion = false, delivery = true),
            )

            // 两层头部结构（commonAncestor -> header -> statusNode）下不越界串读正文中的无关预计送达文案。
            val shallowRoot = node().apply { packageName = MEITUAN_PACKAGE }
            val shallowContent = add(shallowRoot, id = "f_o")
            val shallowHeader = add(shallowContent, id = "h2r")
            add(shallowHeader, "配送中")
            add(shallowHeader, "预计18:20送达")
            add(shallowContent, "预计19:50送达")
            val shallowInfo = add(shallowContent)
            add(shallowInfo, "订单信息")
            val shallowNumRow = add(shallowInfo)
            add(shallowNumRow, "订单号码")
            add(shallowNumRow, expected)
            CurrentWindowShadow.root = shallowRoot
            assertEquals(
                MeituanPage.Verified(mapOf("status" to "配送中", "arrival" to "预计18:20送达", "distance" to "")),
                service.inspectMeituanPage(expected, allowExpansion = false, delivery = true),
            )

            // 旧详情可能仍留在广告、登录或授权弹窗后面，不能读取或展开。
            for ((label, blocked) in listOf(
                "跳过广告" to MeituanPage.OPENING_AD, "跳过 3s" to MeituanPage.OPENING_AD,
                "身份核实" to MeituanPage.NEEDS_LOGIN, "切换账号" to MeituanPage.NEEDS_LOGIN,
                "同意并继续" to MeituanPage.NEEDS_USER, "确认支付" to MeituanPage.NEEDS_USER,
            )) {
                CurrentWindowShadow.root = detail1271(expected, "订单已完成").also { add(it, label) }
                assertEquals(label, blocked, service.inspectMeituanPage(expected, allowExpansion = true))
            }

            // 首页返回 HOME。
            val home = node().apply { packageName = MEITUAN_PACKAGE }
            add(home, "外卖")
            add(home, "我的")
            CurrentWindowShadow.root = home
            assertEquals(MeituanPage.HOME, service.inspectMeituanPage(expected, allowExpansion = false))
        } finally {
            CurrentWindowShadow.root = null
            controller.destroy()
        }
    }

    @Test fun meituanBindsOnlyOneFullNumberToItsOwnVisibleRow() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val expected = "0012345678901234"
        val verified = MeituanPage.Verified(mapOf("status" to "订单已完成"))
        fun add(parent: AccessibilityNodeInfo, label: String? = null) = node(label).apply {
            packageName = MEITUAN_PACKAGE
            shadowOf(parent).addChild(this)
        }
        // 故意不给混淆 ID。标题、号码行各允许一层包装，但必须同属一个详情。
        fun inspect(splitPage: Boolean = false, buildRow: (AccessibilityNodeInfo, AccessibilityNodeInfo) -> Unit): MeituanPage {
            val root = node().apply { packageName = MEITUAN_PACKAGE }
            val detail = add(root)
            add(add(if (splitPage) add(root) else detail), "订单已完成")
            val info = add(detail)
            add(add(info), "订单信息")
            buildRow(info, add(info))
            CurrentWindowShadow.root = root
            return controller.get().inspectMeituanPage(expected, allowExpansion = false)
        }
        try {
            assertEquals(verified, inspect { _, row -> add(row, "订单编号：0012 3456 7890 1234").text = "" })
            assertEquals(verified, inspect { _, row ->
                add(add(row), "订单号:")
                add(row, expected)
            })
            assertEquals(MeituanPage.WRONG_ORDER, inspect { _, row -> add(row, "订单号：1012345678901234") })
            assertEquals(MeituanPage.WAITING, inspect { _, row -> add(row, "订单号：****1234") })
            assertEquals(MeituanPage.WAITING, inspect { _, row -> add(row, "退款订单号：$expected") })
            // B 的号码不可读，父区块还列出了原订单 A。不能把 B 的配送状态写给 A。
            assertEquals(MeituanPage.WAITING, inspect { _, group ->
                val current = add(group)
                add(current, "订单号码")
                add(current, "****1234")
                val previous = add(group)
                add(previous, "原订单号")
                add(previous, expected)
            })
            assertEquals(MeituanPage.WAITING, inspect { _, group ->
                add(add(group), "订单号码")
                val previous = add(group)
                add(previous, "原订单号")
                add(previous, expected)
            })
            assertEquals(MeituanPage.WAITING, inspect { _, row ->
                add(row, "订单号")
                add(row, "****1234")
                add(row, expected)
            })
            assertEquals(MeituanPage.WAITING, inspect(true) { _, row -> add(row, "订单号：$expected") })
            assertEquals(MeituanPage.WAITING, inspect { _, row ->
                add(row, "订单编号：1012345678901234").text = "订单号：$expected"
            })
            assertEquals(MeituanPage.WAITING, inspect { info, row ->
                add(info, "订单号码")
                add(row, expected)
            })
            assertEquals(MeituanPage.WAITING, inspect { info, row ->
                add(row, "订单号码")
                add(add(info), expected)
            })
            assertEquals(MeituanPage.WAITING, inspect { info, row ->
                add(row, "订单号码：$expected")
                add(add(info), "订单编号：1012345678901234")
            })
            assertEquals(MeituanPage.WAITING, inspect { _, row ->
                add(row, "订单号码")
                add(row, expected)
                add(row, "1012345678901234")
            })
            assertEquals(MeituanPage.WAITING, inspect { _, row ->
                add(row, "订单号码")
                add(row, expected).isVisibleToUser = false
                add(row, expected).isEditable = true
                add(row, expected).packageName = "other.app"
            })
        } finally {
            CurrentWindowShadow.root = null
            controller.destroy()
        }
    }

    @Suppress("DEPRECATION")
    private fun node(description: String? = null) = AccessibilityNodeInfo.obtain().apply {
        packageName = CAINIAO_PACKAGE
        isVisibleToUser = true
        contentDescription = description
    }
}

/** 只替换系统提供根节点的入口，节点遍历和过滤运行真实服务代码。 */
@Implements(AccessibilityService::class)
class CurrentWindowShadow : ShadowAccessibilityService() {
    @Implementation
    protected fun getRootInActiveWindow(): AccessibilityNodeInfo? = root

    companion object {
        var root: AccessibilityNodeInfo? = null
    }
}
