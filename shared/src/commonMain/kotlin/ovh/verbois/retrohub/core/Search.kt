package ovh.verbois.retrohub.core

/** Case- and accent-insensitive search text, without intermediate character lists. */
fun searchKey(text: String): String = buildString(text.length) {
    for (character in text.lowercase()) {
        val normalized = when (character) {
            'à', 'â', 'ä', 'á', 'ã', 'å' -> 'a'
            'é', 'è', 'ê', 'ë' -> 'e'
            'î', 'ï', 'í', 'ì' -> 'i'
            'ô', 'ö', 'ó', 'ò', 'õ' -> 'o'
            'ù', 'û', 'ü', 'ú' -> 'u'
            'ç' -> 'c'
            'ñ' -> 'n'
            else -> character
        }
        if (normalized.isLetterOrDigit() || normalized == ' ') append(normalized)
    }
}
