package com.life0423.carddock.data

import com.life0423.carddock.demo.TemplateCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SkillFileTest {
    private val catalog = TemplateCatalog.templates
    private val rule = catalog.first().rule
    private val text = SkillFile.export("我的快递", rule)

    @Test fun exportedRuleRoundTripsWithoutUserDataOrLocalIdentity() {
        val candidate = SkillFile.import(text.byteInputStream(), catalog)
        assertEquals(rule, candidate.rule)
        assertEquals("我的快递", candidate.title)
        assertEquals(catalog.first().kind, candidate.kind)
    }

    @Test fun invalidOrUnsupportedFilesFailBeforeBecomingDrafts() {
        val invalid = listOf(
            "{}", text.dropLast(2), text.replace("carddock.skill", "alien"),
            text.replace("\"version\": 1", "\"version\": 2"),
            text.replace("\"schemaVersion\": 1", "\"schemaVersion\": 9"),
            text.replace("demo.express", "unknown.source"), text.replace("parcel-demo-001", "other.target"),
            text.replace("assertTarget", "shell"), text.replace("pickupCode", "unsupportedField"),
            " ".repeat(65537),
        )
        invalid.forEach { input ->
            assertThrows(IllegalArgumentException::class.java) { SkillFile.import(input.byteInputStream(), catalog) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            SkillFile.import(byteArrayOf(0xc1.toByte(), 0xff.toByte()).inputStream(), catalog)
        }
    }
}
