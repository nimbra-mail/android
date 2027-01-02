package com.riangle.nimbra.model

import java.io.File
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words on a running notice's two buttons, read from the app's own resources. */
class ToastWordsTest {
    @Test fun stopAndUndoReadDifferentlyInEveryLanguage() {
        val folders = File("src/main/res").listFiles { file -> File(file, "strings_selection.xml").exists() }.orEmpty()
        assertTrue(folders.any { it.name == "values-fr" })
        for (folder in folders) {
            val text = File(folder, "strings_selection.xml").readText()
            val (stop, undo) = listOf("toast_stop", "toast_undo_all").map { name ->
                requireNotNull(Regex("<string name=\"$name\">(.+?)</string>").find(text)) { "$name in ${folder.name}" }.groupValues[1]
            }
            assertNotEquals(folder.name, stop, undo)
        }
    }
}
