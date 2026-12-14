package ovh.verbois.retrohub.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The interface catalogues of the screens: every language has every key, with the same placeholders. */
class InterfaceStringsTest {
    private val resources = File("src/commonMain/composeResources")
    private val languages = listOf("values", "values-fr", "values-de", "values-es", "values-it", "values-nl", "values-pt")
    private val catalogues = listOf("components", "console", "game", "home", "library", "mobile", "nav", "shell")
    private val placeholder = Regex("%\\d+\\$[sd]")

    /** key (with the plural quantity) to its text, for one catalogue of one language. */
    private fun read(language: String, catalogue: String): Map<String, String> {
        val text = File(resources, "$language/strings_$catalogue.xml").readText()
        val entries = mutableMapOf<String, String>()
        Regex("<string name=\"([^\"]+)\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { entries[it.groupValues[1]] = it.groupValues[2] }
        Regex("<plurals name=\"([^\"]+)\">(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { plural ->
            Regex("<item quantity=\"(\\w+)\">(.*?)</item>").findAll(plural.groupValues[2]).forEach {
                entries["${plural.groupValues[1]}#${it.groupValues[1]}"] = it.groupValues[2]
            }
        }
        return entries
    }

    @Test
    fun everyLanguageHasEveryKey() {
        for (catalogue in catalogues) {
            val source = read("values", catalogue)
            assertTrue(source.isNotEmpty(), "empty catalogue $catalogue")
            for (language in languages.drop(1)) {
                assertEquals(source.keys, read(language, catalogue).keys, "$language/$catalogue")
            }
        }
    }

    @Test
    fun translationsKeepThePlaceholders() {
        for (catalogue in catalogues) {
            val source = read("values", catalogue)
            for (language in languages.drop(1)) {
                read(language, catalogue).forEach { (key, text) ->
                    assertEquals(
                        placeholder.findAll(source.getValue(key)).map { it.value }.toSet(),
                        placeholder.findAll(text).map { it.value }.toSet(),
                        "$language/$catalogue/$key",
                    )
                    assertTrue(text.isNotBlank(), "$language/$catalogue/$key is empty")
                }
            }
        }
    }
}
