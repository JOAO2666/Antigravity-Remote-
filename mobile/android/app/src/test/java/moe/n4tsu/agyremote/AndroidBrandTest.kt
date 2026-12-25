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
            assertFalse(it.path, it.readLines().any { line ->
                "name=\"app_credits\"" !in line && line.contains("AGY Remote", ignoreCase = true)
            })
        }
        assertEquals("moe.n4tsu.agyremote", BuildConfig.APPLICATION_ID)
        assertEquals("https://github.com/JOAO2666/Antigravity-Remote-", moe.n4tsu.agyremote.ui.sheets.REPO_URL)
        val credits = File(resources, "values-pt-rBR/strings.xml").readLines().single { "name=\"app_credits\"" in it }
        assertTrue("Android Workspace" in credits && "Antigravity AGY Remote" in credits)
        assertEquals(if (BuildConfig.WATCH) "1.4.0-watch" else "1.4.0", BuildConfig.VERSION_NAME)
        assertEquals(15, BuildConfig.VERSION_CODE)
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
