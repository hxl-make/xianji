package com.xianji.app.ui.theme

import androidx.compose.ui.graphics.vector.ImageVector
import com.xianji.app.data.Category
import org.junit.Assert.assertTrue
import org.junit.Test

/** 图标路径写错会让第一个界面就崩溃，这里提前全部解析一遍。 */
class XjIconsTest {
    @Test fun allIconsParse() {
        val icons = XjIcons::class.java.declaredMethods
            .filter { it.parameterCount == 0 && it.returnType == ImageVector::class.java }
            .map { it.invoke(XjIcons) as ImageVector }
        assertTrue("没有找到图标", icons.size > 20)
        Category.entries.forEach { it.icon }
    }
}
