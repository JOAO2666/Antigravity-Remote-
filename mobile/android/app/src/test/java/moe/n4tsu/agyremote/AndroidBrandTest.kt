package moe.n4tsu.agyremote

import moe.n4tsu.agyremote.ui.sheets.addSheetColumns
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AndroidBrandTest {
    @Test fun allLocalesUseAgyAndTheAndroidUpdateIdentityIsStable() {
        val resources = File("src/main/res")
        val catalogs = resources.walkTopDown().filter { it.name == "strings_catalog.xml" }.toList()
        assertTrue(catalogs.size >= 20)
        for (catalog in catalogs) {
            assertTrue(catalog.path, catalog.readText().contains("""<string name="app_name">AGY</string>"""))
        }
        resources.walkTopDown().filter { it.name.startsWith("strings") && it.extension == "xml" }.forEach {
            assertFalse(it.path, it.readText().contains("AGY Remote", ignoreCase = true))
        }
        assertEquals("moe.n4tsu.agyremote", BuildConfig.APPLICATION_ID)
        assertEquals("1.3.7", BuildConfig.VERSION_NAME)
        assertEquals(12, BuildConfig.VERSION_CODE)
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("""android:scheme="agy-rem""""))
    }

    @Test fun tilesAdaptToWidthAndFontScale() {
        assertEquals(4, addSheetColumns(360f - 32, 1f))
        assertEquals(2, addSheetColumns(320f - 32, 1f))
        assertEquals(2, addSheetColumns(360f - 32, 1.3f))
        assertEquals(2, addSheetColumns(360f - 32, 2f))
        assertEquals(4, addSheetColumns(720f - 32, 1.5f))
    }
}
