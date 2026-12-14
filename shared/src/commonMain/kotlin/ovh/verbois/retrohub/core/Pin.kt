package ovh.verbois.retrohub.core

/** Parental code: only its hash is kept on the device. */
object Pin {
    fun valid(pin: String): Boolean = pin.length in 4..8 && pin.all { it.isDigit() }

    fun hash(pin: String): String = sha256("retrohub-pin:$pin".encodeToByteArray())

    fun matches(pin: String, hash: String): Boolean = hash.isNotEmpty() && hash(pin) == hash
}
