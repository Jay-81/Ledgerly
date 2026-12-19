package com.ledgerly.android.core.localization

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationCompletenessTest {

    private val localeFolders = listOf(
        "values-hi",
        "values-ta",
        "values-te",
        "values-kn",
        "values-ml"
    )

    @Test
    fun allSixLanguages_containAllStringKeysWithNonBlankValues() {
        val resDir = resolveResDir()
        val baseStrings = parseStrings(File(resDir, "values/strings.xml"))
        assertThat(baseStrings).isNotEmpty()

        for (folder in localeFolders) {
            val localeFile = File(resDir, "$folder/strings.xml")
            assertThat(localeFile.exists()).isTrue()

            val localizedStrings = parseStrings(localeFile)
            for ((key, _) in baseStrings) {
                assertThat(localizedStrings).containsKey(key)
                assertThat(localizedStrings[key]).isNotNull()
                assertThat(localizedStrings[key]!!.trim()).isNotEmpty()
            }
        }
    }

    private fun resolveResDir(): File {
        val direct = File("src/main/res")
        if (direct.exists()) return direct
        val fromRoot = File("app/src/main/res")
        if (fromRoot.exists()) return fromRoot
        throw IllegalStateException("Could not locate app/src/main/res from ${File(".").absolutePath}")
    }

    private fun parseStrings(xmlFile: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val nodes = doc.getElementsByTagName("string")
        val map = linkedMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as Element
            val name = element.getAttribute("name")
            map[name] = element.textContent
        }
        return map
    }
}
