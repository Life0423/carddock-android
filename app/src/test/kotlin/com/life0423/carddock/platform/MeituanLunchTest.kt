package com.life0423.carddock.platform

import com.life0423.carddock.ai.TemplateRuleCompiler
import com.life0423.carddock.core.engine.EngineResult
import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.port.CompileResult
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.data.SkillFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class MeituanLunchTest {
    /** 真机菜单裁出两行，仅保留资源名、显示文字、子节点顺序。 */
    private fun vivoRows(): LunchNode {
        fun read(node: Element): LunchNode = LunchNode(node.getAttribute("id"), node.getAttribute("text"),
            (0 until node.childNodes.length).mapNotNull { (node.childNodes.item(it) as? Element)?.let(::read) })
        return javaClass.getResourceAsStream("/meituan/vivo-menu-rows.xml")!!.use {
            read(DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement)
        }
    }

    @Test fun splitPricesStayWithTheirMenuRows() {
        val chicken = "真的好吃❤️徐福鸡肉烩饭|【好好吃饭】"
        val beef = "真牛肉..徐福牛肉烩饭【一碗封神】"
        val dishes = visibleLunchDishes(vivoRows())
        val budget = LunchPreferences("50", "", false)
        val fields = (lunchSnapshot(budget, dishes) as DeviceResponse.Ready).snapshot.fields
        assertEquals(listOf("$chicken · ¥16.88", "$beef · ¥21.88"), fields.getValue("meal").lines())
        val lowBudget = lunchSnapshot(budget.copy(budget = "10"), dishes) as DeviceResponse.Failed
        assertTrue(lowBudget.message.contains("10"))
    }

    @Test fun partialSiblingRowsNeverSupplyEachOthersPriceFragments() {
        val page = vivoRows()
        val (chicken, beef) = page.children
        fun LunchNode.withoutFraction(): LunchNode = copy(children = children.filter { it.text != ".88" }.map { it.withoutFraction() })
        val fragments = listOf(chicken.withoutFraction(), beef.copy(children = beef.children.drop(1)),
            chicken.copy(children = chicken.children + LunchNode("", "起")),
            beef.copy(children = beef.children + LunchNode("", "售罄")))
        assertTrue(visibleLunchDishes(page.copy(children = fragments)).isEmpty())
    }

    @Test fun accessibilityMayFlattenAddControlIntoPriceBar() {
        fun label(text: String) = LunchNode("", text)
        val purchase = LunchNode("", "", listOf(label("¥"), label("17"), label(".88"), label("神券价"),
            label("¥23.88"), LunchNode("", "", listOf(label("增加，已添加0份")))))
        val row = LunchNode("", "", listOf(label("鸡肉烩饭"), label(""), label("月售700+"),
            label("一件即送"), label(""), purchase, label("立省¥6")))
        assertEquals("17.88", visibleLunchDishes(row).single().price.toPlainString())
    }

    private fun entry(title: String, price: String, distance: String?, review: String? = null, photo: String? = null): LunchNode =
        LunchNode("layout_food_item","", listOfNotNull(
            LunchNode("txt_food_name", title), LunchNode("txt_food_price", price),
            distance?.let { LunchNode("poi_item_distance",it) }, review?.let { LunchNode("comment_content",it) },
            photo?.let { LunchNode("img_food_pic", it) }
        ))

    @Test fun officialRowsKeepTheirOwnEvidenceAndUnknowns() {
        val image = "https://p0.meituan.net/food/example.jpg"
        val rows = listOf(entry("少辣面", "¥22", "400米", "面很筋道", image),
            entry("少辣饭", "18", "1.1km"), entry("少辣汤", "￥14.50", null),
            entry("少辣鱼", "￥35", "100米", "其他餐品的评价"),
            entry("麻辣牛肉", "¥10", "90米"), entry("疑似原价", "¥5起", "120米"))
        val dishes = visibleLunchDishes(LunchNode("root","", rows + LunchNode("comment_content","全店评价不能给菜品")))
        assertEquals(5, dishes.size)
        val fields = (lunchSnapshot(defaultLunch,dishes) as DeviceResponse.Ready).snapshot.fields
        assertEquals(listOf("少辣面 · ¥22 · 400 米","少辣饭 · ¥18 · 1100 米","少辣汤 · ¥14.50"), fields.getValue("meal").lines())
        assertEquals(image, fields["photo"])
        assertTrue(fields.getValue("reviews").contains("少辣面（同一餐品行可见 1 条，节选）：面很筋道"))
        assertTrue(fields.getValue("reviews").contains("少辣饭：未取得评价"))
        assertFalse(fields.getValue("reviews").contains("其他餐品"))
        assertFalse(fields.getValue("reviews").contains("全店"))
        assertTrue(lunchSnapshot(defaultLunch, dishes.filter { it.name=="麻辣牛肉" }) is DeviceResponse.Failed)
        assertFalse(isLunchPhoto("https://meituan.net.evil.invalid/fake.png"))
    }

    @Test fun summariesKeepMixedOpinionsOnTheirOwnDishAndRetainQuotes() {
        val noodles = entry("少辣面", "20", "100米", "偏辣，分量足")
        val noodlesWithBothReviews = noodles.copy(children = noodles.children + LunchNode("comment_content", "不辣，配送慢"))
        val rice = entry("少辣饭", "18", "200米", "味道偏淡，分量少")
        val soup = entry("少辣汤", "16", "300米")
        val rows = visibleLunchDishes(LunchNode("root", "", listOf(noodlesWithBothReviews, rice, soup)))
        val fields = (lunchSnapshot(defaultLunch, rows) as DeviceResponse.Ready).snapshot.fields
        val summaries = fields.getValue("reviewSummary").lines()
        assertEquals("少辣面（据 2 条可见摘录）：口味「偏辣／不辣」；分量「分量足」；送达「配送慢」", summaries[0])
        assertEquals("少辣饭（据 1 条可见摘录）：口味「味道偏淡」；分量「分量少」", summaries[1])
        assertEquals("少辣汤：未取得评价", summaries[2])
        assertTrue(fields.getValue("reviews").contains("偏辣，分量足 / 不辣，配送慢"))
        assertEquals("未取得评价", (lunchSnapshot(defaultLunch, rows.takeLast(1)) as DeviceResponse.Ready).snapshot.fields["reviewSummary"])
    }

    @Test fun compilerAndImportRoundtripTheActualBudgetTasteAndSort() = runTest {
        val catalog=listOf(lunchTemplate(defaultLunch))
        val compiler=TemplateRuleCompiler(catalog) { _, _ -> error("明确的午餐条件无需模型") }
        val parsed = (compiler.compile("工作日午餐控制在20元以内，清淡，优先附近商家") as CompileResult.Success).template
        assertEquals(LunchPreferences("20","清淡",true),LunchPreferences.fromKey(parsed.rule.targetKey))
        assertTrue(compiler.compile("午餐预算20元，要使用还未领取的优惠券") is CompileResult.Unsupported)
        val imported=SkillFile.import(SkillFile.export("我的午餐",parsed.rule).byteInputStream(), catalog)
        assertEquals(parsed.rule,imported.rule)
        val rows = listOf(entry("清淡蔬菜面","19",null))
        val actual = RuleEngine(object:DeviceGateway{
            override suspend fun inspect(sourceId:String,targetKey:String): DeviceResponse =
                lunchSnapshot(LunchPreferences.fromKey(targetKey)!!,visibleLunchDishes(LunchNode("root","",rows)))
        }, now={100L}).execute(imported.rule)
        assertTrue(actual is EngineResult.Success)
        val snapshot=(actual as EngineResult.Success).snapshot
        assertEquals(100L,snapshot.fetchedAt)
        assertEquals("美团 · 当前可见菜单",snapshot.sourceLabel)
        assertEquals("清淡蔬菜面 · ¥19",snapshot.fields.first().value)
    }
}
