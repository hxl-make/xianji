package com.xianji.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** 中文（values）和英文（values-en）的文字要一一对应，占位符也要一致，不然切到英文会缺字或崩溃。 */
class StringResourcesTest {
    private fun load(dir: String): Map<String, List<String>> {
        val file = File("src/main/res/$dir/strings.xml")
        assertTrue("找不到 ${file.absolutePath}", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val result = linkedMapOf<String, List<String>>()
        val strings = doc.getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val e = strings.item(i) as Element
            result[e.getAttribute("name")] = listOf(e.textContent)
        }
        val plurals = doc.getElementsByTagName("plurals")
        for (i in 0 until plurals.length) {
            val e = plurals.item(i) as Element
            val items = e.getElementsByTagName("item")
            result[e.getAttribute("name")] = (0 until items.length).map { items.item(it).textContent }
        }
        return result
    }

    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    @Test fun everyStringHasAnEnglishVersion() {
        val zh = load("values")
        val en = load("values-en")
        assertEquals("只有中文：${zh.keys - en.keys}", emptySet<String>(), zh.keys - en.keys)
        assertEquals("只有英文：${en.keys - zh.keys}", emptySet<String>(), en.keys - zh.keys)
    }

    @Test fun placeholdersMatch() {
        val zh = load("values")
        val en = load("values-en")
        for ((key, texts) in zh) {
            val expected = texts.flatMap { placeholder.findAll(it).map { m -> m.value }.toList() }.toSet()
            for (text in en.getValue(key)) {
                val actual = placeholder.findAll(text).map { it.value }.toSet()
                assertEquals("$key 的占位符不一致：$text", expected, actual)
            }
        }
    }
}
