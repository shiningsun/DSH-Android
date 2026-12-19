package io.github.jackwener.dsh.feature.extensions

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The system file picker greys out every file whose MIME type is not in the filter, and providers report `.tgz`
 * under many types (`application/x-compressed-tar`, `application/x-compressed`, `application/x-gtar`, …) or none
 * we can list. The plugin file picker therefore asks for everything; the extension is checked after staging
 * (InstallSource), so a wrong file is refused with a message instead of being unselectable.
 */
class ExtensionFilePickerTest {
    @Test fun `plugin file picker does not filter by mime type`() {
        val src = File("src/main/java/io/github/jackwener/dsh/feature/extensions/ExtensionsScreen.kt").also {
            assertTrue("run from the app module: ${it.absolutePath}", it.isFile)
        }.readText()
        val launch = Regex("""ext_add_menu_file\)[^\n]*pick\.launch\(arrayOf\(([^)]*)\)\)""").find(src)
        assertTrue("ExtensionsScreen must launch the file picker from the add-file menu item", launch != null)
        assertTrue("the picker must accept */* (a MIME allow-list hides .tgz files)", launch!!.groupValues[1].trim() == "\"*/*\"")
    }
}
