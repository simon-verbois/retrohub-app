package ovh.verbois.retrohub

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Keeps every translated string catalogue in step with the default one.
 *
 * `values/` holds the English source; each `values-xx/` must contain the same `strings*.xml` files, with
 * exactly the same keys (strings and plurals) and the same positional placeholders (`%1$s`, `%2$d`...).
 * The test scans whatever files exist, so it covers catalogues added by other branches too.
 */
class StringResourcesParityTest {
    private val locales = listOf("fr", "de", "es", "it", "nl", "pt")

    private class Catalogue(val strings: Map<String, String>, val plurals: Map<String, List<String>>) {
        val keys: Set<String> get() = strings.keys + plurals.keys.map { "plurals:$it" }

        /** Placeholder signature per key; for plurals the union over all quantities. */
        val signatures: Map<String, List<String>>
            get() = strings.mapValues { placeholders(it.value) } +
                plurals.map { (name, items) -> "plurals:$name" to items.flatMap(::placeholders).distinct().sorted() }
    }

    private fun resources(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            listOf("src/commonMain/composeResources", "shared/src/commonMain/composeResources")
                .map { File(dir, it) }
                .firstOrNull { it.isDirectory }
                ?.let { return it }
            dir = dir.parentFile
        }
        error("composeResources directory not found")
    }

    private fun catalogueFiles(dir: File): Map<String, File> = dir.listFiles { f -> f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml") }
        .orEmpty()
        .associateBy { it.name }

    private fun parse(file: File): Catalogue {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val strings = linkedMapOf<String, String>()
        val plurals = linkedMapOf<String, List<String>>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            when (node.tagName) {
                "string" -> {
                    assertTrue(strings.put(name, node.textContent) == null, "Duplicate key $name in ${file.path}")
                }

                "plurals" -> {
                    val items = node.getElementsByTagName("item")
                    val texts = (0 until items.length).map { items.item(it).textContent }
                    assertTrue(plurals.put(name, texts) == null, "Duplicate plurals $name in ${file.path}")
                }
            }
        }
        return Catalogue(strings, plurals)
    }

    private fun localeDirs(root: File) = locales.associateWith { File(root, "values-$it") }

    @Test
    fun everyLocaleHasTheSameCataloguesKeysAndPlaceholdersAsTheDefault() {
        val root = resources()
        val base = catalogueFiles(File(root, "values"))
        assertTrue(base.isNotEmpty(), "No default catalogue found")
        val problems = mutableListOf<String>()
        for ((locale, dir) in localeDirs(root)) {
            val translated = catalogueFiles(dir)
            for ((fileName, baseFile) in base) {
                val file = translated[fileName]
                if (file == null) {
                    problems += "$locale: $fileName is missing"
                    continue
                }
                val source = parse(baseFile)
                val target = parse(file)
                (source.keys - target.keys).sorted().forEach { problems += "$locale/$fileName: missing $it" }
                (target.keys - source.keys).sorted().forEach { problems += "$locale/$fileName: unexpected $it" }
                val targetSignatures = target.signatures
                source.signatures.forEach { (key, signature) ->
                    val other = targetSignatures[key]
                    if (other != null && other != signature) {
                        problems += "$locale/$fileName: $key has placeholders $other, expected $signature"
                    }
                }
            }
            (translated.keys - base.keys).sorted().forEach { problems += "$locale: $it has no default catalogue" }
        }
        assertEquals(emptyList(), problems, problems.joinToString("\n"))
    }

    @Test
    fun aKeyIsDefinedInASingleCataloguePerLanguage() {
        val root = resources()
        val dirs = listOf(File(root, "values")) + localeDirs(root).values
        for (dir in dirs) {
            val owners = mutableMapOf<String, String>()
            for ((fileName, file) in catalogueFiles(dir).toSortedMap()) {
                for (key in parse(file).keys) {
                    val previous = owners.put(key, fileName)
                    assertTrue(previous == null, "${dir.name}: $key is defined in $previous and in $fileName")
                }
            }
        }
    }

    @Test
    fun noTranslationIsEmpty() {
        val root = resources()
        val dirs = listOf(File(root, "values")) + localeDirs(root).values
        for (dir in dirs) {
            for ((fileName, file) in catalogueFiles(dir)) {
                val catalogue = parse(file)
                val texts = catalogue.strings.entries.map { it.key to it.value } +
                    catalogue.plurals.flatMap { (name, items) -> items.map { name to it } }
                for ((key, text) in texts) {
                    assertTrue(text.isNotBlank(), "${dir.name}/$fileName: $key is empty")
                }
            }
        }
    }

    private companion object {
        private val PLACEHOLDER = Regex("%\\d+\\$[sd]")

        fun placeholders(text: String): List<String> = PLACEHOLDER.findAll(text).map { it.value }.distinct().sorted().toList()
    }
}
