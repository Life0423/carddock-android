package com.life0423.carddock.phone.business

import android.graphics.Rect
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.core.model.TemplateCategory
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.testing.UiFixture
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 在增强版真实适配器上回放页面证据，并验证主应用卡片字段改名后的比较。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BusinessCardsTest {
    /** 目录使用模板原用途；改名导入后，账单及各种页面读取仍沿用原分类。 */
    @Test fun catalogCategorySurvivesRenamedRuleImport() {
        val expected = mapOf(
            "meituan-latest-total" to TemplateCategory.BILL,
            "mcd-visible-menu" to TemplateCategory.FOOD,
            "file-visible-count" to TemplateCategory.FILE,
            "calendar-next-reminder" to TemplateCategory.CALENDAR,
            "jd-price-${JdProduct.A.sku}" to TemplateCategory.PRICE,
        )
        for ((id, category) in expected) {
            val template = phoneBusinessTemplates.single { it.id == id }
            val data = SkillFile.export("自定义名称", template.rule)
            assertEquals(category, SkillFile.import(data.byteInputStream(), phoneBusinessTemplates).catalogCategory)
        }
    }

    @Test fun jdPublicEvidenceAndComparisonRequireTheSameVariantAndBasis() {
        val product = JdProduct.A
        val price = AppPrice("2199", "CNY", product.variant, "到手价", "已直降100元", 1L)
        val html = """window._itemOnly = ({"item":{"skuId":"${product.sku}","skuName":"显示器","newColorSize":[{"skuId":"${product.sku}","1":"${product.variant}"}]}});"""
        val actual = (verifyJdPage(html, product, price) as DeviceResponse.Ready).snapshot
        assertTrue(verifyJdPage(html.replace(product.variant, "另一规格"), product, price) is DeviceResponse.Failed)
        val template = phoneBusinessTemplates.single { it.rule.sourceId == JD_PACKAGE && it.rule.targetKey == product.sku }
        val rule = template.rule.copy(steps = template.rule.steps.map {
            if (it is RuleStep.ReadField && it.sourceField == "amount") it.copy(outputKey = "my-price") else it
        })
        fun card(name: String, fields: Map<String,String>) = UiFixture.card.copy(id = name, title = name, rule = rule,
            snapshot = CardSnapshot(fields.map { (key, value) -> FieldValue(if (key == "amount") "my-price" else key, key, value) }, 1L, actual.sourceLabel))
        val first = card("首次", actual.fields)
        val second = card("再次", actual.fields + ("amount" to "2179.50"))
        assertTrue(sameSkuComparison(listOf(first, second))!!.contains("¥19.5"))
        assertFalse(sameSkuComparison(listOf(first, card("券后", actual.fields + ("basis" to "券后价"))))!!.contains("相差"))
        assertFalse(sameSkuComparison(listOf(first, card("换规格", actual.fields + ("variant" to "蓝色"))))!!.contains("相差"))
        val unknown = card("未取得优惠条件", actual.fields + ("discount" to "未标明"))
        assertFalse(sameSkuComparison(listOf(unknown, unknown.copy(id = "second")))!!.contains("相差"))
    }

    @Test fun monitorBudgetAndFocusAreRetainedAndEvidenceBelongsToEachSku() {
        val sources = JdProduct.entries.map { DeviceSnapshot(JD_PACKAGE, it.sku,
            mapOf("title" to "${it.titlePrefix} 27英寸", "variant" to it.variant)) }
        val plan = MonitorComparison(MonitorUse.GAME, 4500, MonitorFocus.MOTION)
        assertEquals(plan, monitorConditions(plan.key))
        assertNull(monitorConditions("$MONITOR_PAIR/OFFICE/MOTION/4500"))
        val result = (comparisonSnapshot(plan, sources, PairAdvice(1, 1, 2)) as DeviceResponse.Ready).snapshot
        assertEquals(plan.key, result.targetKey)
        assertTrue("240Hz" in result.fields.getValue("rog"))
        assertFalse("240Hz" in result.fields.getValue("hisense"))
        assertTrue("4500" in result.fields.getValue("check"))
        assertTrue(comparisonSnapshot(plan, sources, PairAdvice(9, 1, 2)) is DeviceResponse.NeedsUser)
    }

    /** 2026-12-03 从京东两个公开页提取的商品主体字段。ROG 已更换规格文案。 */
    @Test fun currentPublicPagesAcceptBothIdentitiesButNeverRelabelTheOldAppPrice() {
        for (product in JdProduct.entries) {
            val html = requireNotNull(javaClass.getResource("/jd/${product.sku}.html")).readText()
            val ready = verifyJdPage(html, product) as DeviceResponse.Ready
            assertEquals(product.currentVariant, ready.snapshot.fields["variant"])
            assertFalse("amount" in ready.snapshot.fields)
            val price = AppPrice("100", "CNY", product.currentVariant, "到手价", null, 1L)
            assertTrue(verifyJdPage(html, product, price) is DeviceResponse.Ready)
            if (product.variant != product.currentVariant) {
                assertTrue(verifyJdPage(html, product, price.copy(variant = product.appVariant)) is DeviceResponse.Failed)
            }
        }
    }

    @Test fun arbitraryJdDemandReachesTheRouteWithItsOriginalGoal() {
        val goal = "京东看看这台冰箱的黑色 420L 款多少钱"
        val template = jdParameterDemand(goal)!!
        assertEquals("product-price/$goal", template.rule.targetKey)
        assertEquals(RuleStep.AssertTarget(template.rule.targetKey), template.rule.steps.first())
        assertNull(jdParameterDemand("京东查看快递"))
    }

    @Test fun latestTakeoutRequiresTheEntireResultListAndAUniqueNewestMinute() {
        val list = listOf(
            DetailNode(-1, null, "bar", "", true, Rect(0,0,320,30)),
            DetailNode(0, null, "text", "搜索我的订单", true, Rect(20,3,110,26)),
            DetailNode(-1, null, "android.widget.ScrollView", "", true, Rect(0,30,320,600)),
            DetailNode(2, null, "group", "", true, Rect(0,30,320,380)),
            DetailNode(3, null, "row", "", true, Rect(0,30,320,205)),
            DetailNode(4, null, "text", "已完成", true, Rect(10,45,75,70)),
            DetailNode(4, null, "text", "下单时间：2026-11-25 12:45", true, Rect(30,80,280,100)),
            DetailNode(3, null, "row", "", true, Rect(0,205,320,380)),
            DetailNode(7, null, "text", "已完成", true, Rect(10,240,75,265)),
            DetailNode(7, null, "text", "下单时间：2026-11-29 18:05", true, Rect(30,280,280,300))
        )
        val page = DetailWindow("com.sankuai.meituan", list, false)
        assertEquals(list.last(), page.latestTakeoutRow())
        assertNull(page.copy(nodes = list.mapIndexed { i, n -> if (i == 2) n.copy(scrollable = true) else n }).latestTakeoutRow())
        assertNull(page.copy(nodes = list.dropLast(1) + list.last().copy(label = list[6].label)).latestTakeoutRow())
    }

    @Test fun visibleMenuAndBookSearchUseTheirOfficialItemRows() {
        val shop = "com.mcdonalds.gma.cn:id/"
        fun item(parent: Int, id: String, label: String) = DetailNode(parent, id, null, label, true)
        val menu = DetailWindow("com.mcdonalds.gma.cn", listOf(item(-1,shop+"tv_address","测试门店"),
            item(-1,shop+"tv_buy_type","到店取餐"), item(-1,shop+"rl_item",""), item(2,shop+"tv_name","薯条"),
            item(-1,shop+"rl_menu_item",""), item(4,shop+"tv_name","人气推荐")), false)
        assertEquals(mapOf("items" to "薯条","store" to "测试门店"), pickupMenu(menu))
        assertNull(pickupMenu(menu.copy(nodes = menu.nodes.drop(1))))
        val book = DetailWindow("com.taobao.taobao", listOf(item(-1,"com.taobao.taobao:id/searchEdit","悬疑小说"),
            item(-1,"","筛选"), item(-1,"","测试悬疑小说 19.9元 已售3件").copy(clickable = true),
            item(-1,"","T恤 19.9元").copy(clickable = true)), false)
        assertEquals("测试悬疑小说", visibleBooks(book,"悬疑小说")?.get("titles"))
        assertNull(visibleBooks(book,"其他关键词"))
    }

    @Test fun fileCategoryCountIsBoundToTheChosenTabAndRow() = runTest {
        fun node(parent: Int, id: String, label: String = "", selected: Boolean = false) =
            DetailNode(parent, id, "android.widget.TextView", label, true, Rect(0,0,300,50), selected = selected)
        val page = DetailWindow("com.android.filemanager", listOf(
            node(-1, "navigation"), node(0,"navigation_item_label","首页"), node(0,"navigation_item_label","文件", true),
            node(-1,"row"), node(3,"label","安装包"), node(3,"value","8 项"),
            node(-1,"row"), node(6,"label","图片"), node(6,"value","43 项")
        ), false)
        val answer = readVisibleCount("com.android.filemanager", "文件", "安装包", { true }, { page }) { _,_ -> false }
        assertEquals("8 项", (answer as DeviceResponse.Ready).snapshot.fields["quantity"])
    }
}
