package com.life0423.carddock.ui

import android.content.pm.ApplicationInfo
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.demo.TemplateCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 同一个来源可以有多种用途，装饰图不能由一个字或者恰好排在最前的应用决定。 */
class PaperCoverRulesTest {
    @Test fun wholeNamesWinOverShorterBrandFragments() {
        assertNotEquals(PaperArt.Books, paperArtFor("小红书"))
        assertNotEquals(PaperArt.Books, paperArtFor("飞书"))
        assertEquals(PaperArt.Books, paperArtFor("微信读书"))
        assertNotEquals(PaperArt.Letter, paperArtFor("QQ音乐"))
        assertNull(paperArtFor("吃鸡助手"))
        assertNull(paperArtFor("书签同步"))
    }

    @Test fun specificDestinationsAndExistingStartersKeepTheirMeaning() {
        assertEquals(PaperArt.Meal, paperArtFor("京东秒送"))
        assertEquals(PaperArt.Meal, paperArtFor("淘宝闪购"))
        assertEquals(PaperArt.Order, paperArtFor("美团订单"))
        assertEquals(PaperArt.Parcel, paperArtFor("菜鸟驿站"))
        assertEquals(PaperArt.Letter, paperArtFor("学习通消息"))
        assertEquals(PaperArt.Sports, paperArtFor("微信 · 南望体育"))
        Starter.entries.forEach { assertEquals(it.title, it.art, paperArtFor(it.title)) }
    }

    @Test fun savedPageAndUseComeBeforeSource() {
        assertEquals(PaperArt.Sports, sceneForCard("微信", "南望体育", "com.tencent.mm"))
        assertEquals(PaperArt.Letter, sceneForCard("校园", "消息", "com.chaoxing.mobile"))
        assertEquals(PaperArt.Meal, sceneForCard("京东", "京东秒送", "com.jingdong.app.mall"))
        assertEquals(PaperArt.Music, sceneForCard("QQ音乐"))
        assertEquals(PaperArt.Photos, sceneForCard("小红书", category = ApplicationInfo.CATEGORY_SOCIAL))
        assertEquals(PaperArt.Chat, sceneForCard("好友", packageName = "com.tencent.mm"))
        assertEquals(PaperArt.Clock, sceneForCard("Morning", appName = "Clock"))
    }

    @Test fun declaredCategoryWorksWithoutAppAliases() {
        assertEquals(PaperArt.Music, sceneForCard("Nocturne", category = ApplicationInfo.CATEGORY_AUDIO))
        assertEquals(PaperArt.Photos, sceneForCard("流光", category = ApplicationInfo.CATEGORY_IMAGE))
        assertEquals(PaperArt.Game, sceneForCard("原神", category = ApplicationInfo.CATEGORY_GAME))
        assertNull(sceneForCard("Clockwork"))
        assertNull(sceneForCard("山岚", packageName = "org.example.mystery"))
        assertNull(sceneForCard("山岚", category = 42))
    }

    @Test fun gameNamesAndShoppingDestinationsDoNotInheritTransportOrPlatformArt() {
        assertEquals(PaperArt.Game, sceneForCard("地铁跑酷", category = ApplicationInfo.CATEGORY_GAME))
        assertEquals(PaperArt.Game, sceneForCard("模拟地铁", category = ApplicationInfo.CATEGORY_GAME))
        assertEquals(PaperArt.Shopping, sceneForCard("抖音商城"))
        assertEquals(PaperArt.Shopping, sceneForCard("微信", "微信购物", "com.tencent.mm"))
        assertEquals(PaperArt.Map, sceneForCard("地铁导航"))
        assertEquals(PaperArt.Video, sceneForCard("抖音"))
    }

    @Test fun renamingATaskKeepsItsTemplateButAnAppPageUsesItsOwnPurpose() {
        val task = CardRecord("task", "我的午餐", TemplateKind.EXPRESS)
        assertEquals(PaperArt.Parcel, task.templateArt)
        assertEquals(PaperArt.Books, task.copy(kind = TemplateKind.READING).templateArt)
        assertNull(task.copy(page = PageTarget(null, 0, controlActivity = "example.meal/.Main")).templateArt)
    }

    @Test fun savedDemoTasksKeepTheSameIllustrationsAsTheCatalogAfterRenaming() {
        val expected = mapOf(
            "express-pickup" to PaperArt.Pickup,
            "delivery-status" to PaperArt.Courier,
            "travel-overview" to PaperArt.Train,
        )
        for ((id, art) in expected) {
            val template = TemplateCatalog.templates.single { it.id == id }
            val card = CardRecord(id, "我的收藏", template.kind, template.rule)
            assertEquals(id, art, template.catalogArt)
            assertEquals(id, art, card.templateArt)
        }
    }

    @Test fun mixedGroupsRemainNeutralInBothOrders() {
        val mixed = listOf(PaperArt.Clock, PaperArt.Calendar)
        assertEquals(PaperArt.Portfolio, sceneForDeck("Daily", mixed))
        assertEquals(PaperArt.Portfolio, sceneForDeck("Daily", mixed.reversed()))
        assertEquals(PaperArt.Portfolio, sceneForDeck("Daily", listOf(null, PaperArt.Meal)))
        assertEquals(PaperArt.Meal, sceneForDeck("今天吃什么", mixed))
        assertEquals(PaperArt.Chat, sceneForDeck("好友", listOf(PaperArt.Chat, PaperArt.Chat)))
    }

    @Test fun fallbackUsesAStableNonSemanticMount() {
        val packages = List(60) { "org.example.unknown$it" }
        val covers = packages.associateWith(::stationeryFor)
        assertEquals(setOf(PaperArt.Stamp, PaperArt.Tape, PaperArt.Clip), covers.values.toSet())
        assertEquals(covers, packages.reversed().associateWith(::stationeryFor))
    }
}
