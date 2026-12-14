package ovh.verbois.retrohub.core

/**
 * The languages the interface is translated into. [tag] is the BCP 47 language tag the platform
 * understands (it matches the `values-xx` resource folders and `res/xml/locales_config.xml`);
 * [nativeName] is the language written in itself, the same in every interface language.
 */
enum class InterfaceLanguage(val tag: String, val nativeName: String) {
    ENGLISH("en", "English"),
    FRENCH("fr", "Français"),
    GERMAN("de", "Deutsch"),
    SPANISH("es", "Español"),
    ITALIAN("it", "Italiano"),
    DUTCH("nl", "Nederlands"),
    PORTUGUESE("pt", "Português"),
    ;

    companion object {
        /** The language of a BCP 47 tag such as "fr" or "pt-BR"; null when the app is not translated into it. */
        fun fromTag(tag: String?): InterfaceLanguage? {
            val language = tag?.substringBefore('-')?.substringBefore('_')?.lowercase() ?: return null
            return entries.firstOrNull { it.tag == language }
        }
    }
}
