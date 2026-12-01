package com.life0423.carddock.ui

import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.LUNCH_SOURCE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LunchCoverTest {
    @Test fun readsOnlyTheVerifiedPhotoFieldEvenWhenOutputKeysAreRenamed() {
        val url = "https://p0.meituan.net/food/dish.png"
        val rule = RuleSpec(id = "lunch", sourceId = LUNCH_SOURCE, targetKey = "30||price", steps = listOf(
            RuleStep.ReadField("reviews", "photo", "摘录"), RuleStep.ReadField("photo", "dishImage", "餐品图"),
        ))
        val fields = listOf(FieldValue("photo", "摘录", "https://p0.meituan.net/food/other.png"),
            FieldValue("dishImage", "餐品图", url))
        assertEquals(url, lunchPhotoUrl(rule, fields))
        assertNull(lunchPhotoUrl(rule.copy(sourceId = "demo.delivery"), fields))
        assertNull(lunchPhotoUrl(rule, fields.take(1)))
        assertNull(lunchPhotoUrl(rule, listOf(FieldValue("dishImage", "餐品图", "https://other.example/food.png"))))
    }
}
