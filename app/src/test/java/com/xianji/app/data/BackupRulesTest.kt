package com.xianji.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** 家庭身份（成员 id、家庭密钥）不随系统备份或换机带走（验收报告 F-04）。 */
class BackupRulesTest {
    /** FamilyRepository 用的 DataStore 名字是 "family"，文件在 files/datastore/family.preferences_pb。 */
    private val familyFile = "datastore/family.preferences_pb"

    private fun excludes(path: String, section: String? = null): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$path"))
        val root = section?.let { doc.getElementsByTagName(it).item(0) as Element } ?: doc.documentElement
        val nodes = root.getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .filter { it.getAttribute("domain") == "file" }
            .map { it.getAttribute("path") }
    }

    @Test fun oldAndroidBackupSkipsFamilyIdentity() {
        assertEquals(listOf(familyFile), excludes("backup_rules.xml"))
    }

    @Test fun cloudBackupAndDeviceTransferSkipFamilyIdentity() {
        assertEquals(listOf(familyFile), excludes("data_extraction_rules.xml", "cloud-backup"))
        assertEquals(listOf(familyFile), excludes("data_extraction_rules.xml", "device-transfer"))
    }

    @Test fun manifestUsesTheRules() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue("DataStore 名字改了要同步改备份规则", File("src/main/java/com/xianji/app/data/FamilyRepository.kt").readText().contains("preferencesDataStore(name = \"family\")"))
    }
}
