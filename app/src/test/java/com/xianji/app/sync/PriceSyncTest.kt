package com.xianji.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 价格、营养种类、月度汇报和家庭人数在新旧版本混用时的同步规则。 */
class PriceSyncTest {
    private fun dto(updatedAt: Long, price: Long?, fields: Int = ItemDto.FIELDS, status: String = "ACTIVE") = ItemDto(
        uid = "milk", name = "牛奶", category = "FOOD", location = "FRIDGE", quantity = 2, expiry = 20_400, remindDays = 3,
        addedBy = "妈妈", createdAt = 1, status = status, updatedAt = updatedAt,
        priceCents = price, food = price?.let { "MILK" }, grams = price?.let { 250 }, fields = fields,
    )

    @Test fun oldPhoneDoesNotWipePrice() {
        val local = dto(updatedAt = 10, price = 1250)
        // 爸爸用旧版本把牛奶标成吃完了：发来的物品更新，但没有价格这几项
        val fromOld = dto(updatedAt = 20, price = null, fields = 1, status = "USED")
        val merged = SyncMerge.keepNewFields(fromOld, local)
        assertTrue(SyncMerge.remoteWins(local, merged))
        assertEquals("USED", merged.status)
        assertEquals(1250L, merged.priceCents)
        assertEquals("MILK", merged.food)
        assertEquals(250, merged.grams)
    }

    @Test fun newPhoneCanClearPrice() {
        val local = dto(updatedAt = 10, price = 1250)
        val cleared = dto(updatedAt = 20, price = null)
        assertNull(SyncMerge.keepNewFields(cleared, local).priceCents)
    }

    @Test fun newItemFromOldPhoneHasNoPrice() {
        val fromOld = dto(updatedAt = 20, price = null, fields = 1)
        assertNull(SyncMerge.keepNewFields(fromOld, null).priceCents)
    }

    @Test fun oldJsonWithoutNewFieldsDecodesAsOldVersion() {
        // 1.2.0 发来的物品：没有 priceCents / food / grams / fields
        val json = """{"uid":"u1","name":"牛奶","category":"FOOD","location":"FRIDGE","quantity":1,"expiry":20400,""" +
            """"remindDays":3,"addedBy":"我","createdAt":1,"status":"ACTIVE","updatedAt":5,"deleted":false}"""
        val decoded = SyncJson.decodeFromString(ItemDto.serializer(), json)
        assertEquals(1, decoded.fields)
        assertNull(decoded.priceCents)
        // 新版本发出去的都带上字段版本
        val encoded = SyncJson.encodeToString(ItemDto.serializer(), dto(updatedAt = 5, price = 990))
        assertTrue(encoded.contains("\"fields\":${ItemDto.FIELDS}"))
        assertTrue(encoded.contains("\"priceCents\":990"))
    }

    @Test fun oldStateWithoutHouseholdDecodes() {
        val json = """{"t":"state","members":[],"items":[],"messages":[{"uid":"m","authorId":"a","authorName":"妈妈","text":"hi","createdAt":1}]}"""
        val state = SyncJson.decodeFromString(Msg.serializer(), json) as State
        assertNull(state.household)
        assertNull(state.messages.single().content)
    }

    private fun report(createdAt: Long, author: String) =
        MessageDto("report:f:2026-10", "xianji", author, "10 月家庭汇报", listOf("*"), createdAt, content = "{}")

    @Test fun duplicateReportsConvergeOnTheEarliest() {
        val mine = report(createdAt = 2_000, author = "鲜记")
        val theirs = report(createdAt = 1_000, author = "Xianji")
        assertTrue(SyncMerge.reportWins(mine, theirs))
        assertFalse(SyncMerge.reportWins(theirs, mine))
        // 同一毫秒：两边按同样的规则选，结果一样
        val a = report(createdAt = 1_000, author = "鲜记")
        assertTrue(SyncMerge.reportWins(a, theirs) != SyncMerge.reportWins(theirs, a))
        assertFalse(SyncMerge.reportWins(a, a))
    }

    @Test fun householdLatestWins() {
        assertTrue(SyncMerge.remoteWins(null, HouseholdDto(4, 10)))
        assertTrue(SyncMerge.remoteWins(HouseholdDto(4, 10), HouseholdDto(0, 20)))
        assertFalse(SyncMerge.remoteWins(HouseholdDto(4, 20), HouseholdDto(5, 10)))
        assertFalse(SyncMerge.remoteWins(HouseholdDto(4, 20), HouseholdDto(4, 20)))
    }
}
