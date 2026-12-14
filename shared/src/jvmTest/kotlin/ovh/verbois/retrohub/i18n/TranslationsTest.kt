package ovh.verbois.retrohub.i18n

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every translated resource file has the keys and placeholders of the English source. */
class TranslationsTest {
    private val languages = listOf("fr", "de", "es", "it", "nl", "pt")
    private val entry = Regex("""<(string|plurals)\s+name="([^"]+)"[^>]*?(?:/>|>(.*?)</\1>)""", RegexOption.DOT_MATCHES_ALL)
    private val placeholder = Regex("""%(\d+)\$[sd]""")

    private fun roots() = listOf(
        File("src/commonMain/composeResources"),
        File("../app/src/main/res"),
    )

    /** key to the sorted placeholders found in its text. */
    private fun read(file: File): Map<String, List<String>> = entry.findAll(file.readText()).associate { match ->
        val body = match.groupValues[3]
        match.groupValues[2] to placeholder.findAll(body).map { it.value }.distinct().sorted().toList()
    }

    @Test
    fun everyLanguageTranslatesEveryKeyWithTheSamePlaceholders() {
        var checked = 0
        for (root in roots()) {
            val sources = File(root, "values")
                .listFiles { f -> f.name.startsWith("strings") || f.name == "qr_strings.xml" }
                .orEmpty()
                .sortedBy { it.name }
            assertTrue(sources.isNotEmpty(), "No English resources in $root")
            for (source in sources) {
                val english = read(source)
                for (language in languages) {
                    val file = File(root, "values-$language/${source.name}")
                    assertTrue(file.exists(), "Missing $file")
                    val translated = read(file)
                    assertEquals(english.keys, translated.keys, "Keys differ in $file")
                    for ((key, args) in english) {
                        val expected = args.takeIf { it.isNotEmpty() } ?: continue
                        assertEquals(expected, translated.getValue(key), "Placeholders of $key differ in $file")
                    }
                    checked += english.size
                }
            }
        }
        assertTrue(checked > 0)
    }

    @Test
    fun noLanguageHasAFileTheEnglishSourceLacks() {
        for (root in roots()) {
            val english = File(root, "values").list().orEmpty().toSet()
            for (language in languages) {
                val extra = File(root, "values-$language").list().orEmpty().filter { it.endsWith(".xml") && it !in english }
                assertTrue(extra.isEmpty(), "values-$language has $extra with no English source")
            }
        }
    }
}
