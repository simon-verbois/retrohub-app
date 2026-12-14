package ovh.verbois.retrohub.core

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import ovh.verbois.retrohub.emulation.deviceLanguageCode
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Injectable clock: tests freeze time, the application reads the system time. */
fun interface AppClock {
    fun now(): Instant

    companion object {
        val System = AppClock { Clock.System.now() }
    }
}

/**
 * The words of the formatters below, per interface language. Compose resources can only be read from a composable
 * or a suspend function, and these formatters are plain functions used everywhere, so their few words live here.
 * Templates use `{0}` and `{1}`. A language without an entry falls back to English.
 */
internal class TimeWords(
    val months: List<String>,
    val today: String,
    val yesterday: String,
    /** `{0}` is the day (today, yesterday or a date), `{1}` the time. */
    val dayAtTime: String,
    /** `{0}` is the day of the month, `{1}` the abbreviated month name. */
    val dayMonth: String,
    /** « Played on 8 Nov at 21:14 »: `{0}` is a numeric date. */
    val playedOn: String,
    /** « Played today at 21:14 »: `{0}` is a relative day. */
    val played: String,
    val justNow: String,
    val minutesAgo: String,
    val hoursAgo: String,
    val hourUnit: String,
    val minuteUnit: String,
    val lessThanMinute: String,
    val byteUnits: List<String>,
    val decimalSeparator: Char,
)

private val ENGLISH_WORDS =
    TimeWords(
        months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
        today = "today",
        yesterday = "yesterday",
        dayAtTime = "{0} at {1}",
        dayMonth = "{0} {1}",
        playedOn = "Played on {0}",
        played = "Played {0}",
        justNow = "Just now",
        minutesAgo = "{0} min ago",
        hoursAgo = "{0} h ago",
        hourUnit = "h",
        minuteUnit = "min",
        lessThanMinute = "less than a minute",
        byteUnits = listOf("B", "KB", "MB", "GB", "TB"),
        decimalSeparator = '.',
    )

private val TIME_WORDS =
    mapOf(
        "en" to ENGLISH_WORDS,
        "fr" to TimeWords(
            months = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc."),
            today = "aujourd’hui",
            yesterday = "hier",
            dayAtTime = "{0} à {1}",
            dayMonth = "{0} {1}",
            playedOn = "Jouée le {0}",
            played = "Jouée {0}",
            justNow = "À l’instant",
            minutesAgo = "il y a {0} min",
            hoursAgo = "il y a {0} h",
            hourUnit = "h",
            minuteUnit = "min",
            lessThanMinute = "moins d’une minute",
            byteUnits = listOf("o", "Ko", "Mo", "Go", "To"),
            decimalSeparator = ',',
        ),
        "de" to TimeWords(
            months = listOf("Jan.", "Feb.", "März", "Apr.", "Mai", "Juni", "Juli", "Aug.", "Sept.", "Okt.", "Nov.", "Dez."),
            today = "heute",
            yesterday = "gestern",
            dayAtTime = "{0} um {1}",
            dayMonth = "{0}. {1}",
            playedOn = "Gespielt am {0}",
            played = "Gespielt {0}",
            justNow = "Gerade eben",
            minutesAgo = "vor {0} Min.",
            hoursAgo = "vor {0} Std.",
            hourUnit = "Std.",
            minuteUnit = "Min.",
            lessThanMinute = "weniger als eine Minute",
            byteUnits = listOf("B", "KB", "MB", "GB", "TB"),
            decimalSeparator = ',',
        ),
        "es" to TimeWords(
            months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic"),
            today = "hoy",
            yesterday = "ayer",
            dayAtTime = "{0} a las {1}",
            dayMonth = "{0} {1}",
            playedOn = "Jugado el {0}",
            played = "Jugado {0}",
            justNow = "Ahora mismo",
            minutesAgo = "hace {0} min",
            hoursAgo = "hace {0} h",
            hourUnit = "h",
            minuteUnit = "min",
            lessThanMinute = "menos de un minuto",
            byteUnits = listOf("B", "KB", "MB", "GB", "TB"),
            decimalSeparator = ',',
        ),
        "it" to TimeWords(
            months = listOf("gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic"),
            today = "oggi",
            yesterday = "ieri",
            dayAtTime = "{0} alle {1}",
            dayMonth = "{0} {1}",
            playedOn = "Giocato il {0}",
            played = "Giocato {0}",
            justNow = "Adesso",
            minutesAgo = "{0} min fa",
            hoursAgo = "{0} h fa",
            hourUnit = "h",
            minuteUnit = "min",
            lessThanMinute = "meno di un minuto",
            byteUnits = listOf("B", "KB", "MB", "GB", "TB"),
            decimalSeparator = ',',
        ),
        "nl" to TimeWords(
            months = listOf("jan.", "feb.", "mrt.", "apr.", "mei", "jun.", "jul.", "aug.", "sep.", "okt.", "nov.", "dec."),
            today = "vandaag",
            yesterday = "gisteren",
            dayAtTime = "{0} om {1}",
            dayMonth = "{0} {1}",
            playedOn = "Gespeeld op {0}",
            played = "Gespeeld {0}",
            justNow = "Zojuist",
            minutesAgo = "{0} min geleden",
            hoursAgo = "{0} u geleden",
            hourUnit = "u",
            minuteUnit = "min",
            lessThanMinute = "minder dan een minuut",
            byteUnits = listOf("B", "KB", "MB", "GB", "TB"),
            decimalSeparator = ',',
        ),
        "pt" to TimeWords(
            months = listOf("jan.", "fev.", "mar.", "abr.", "mai.", "jun.", "jul.", "ago.", "set.", "out.", "nov.", "dez."),
            today = "hoje",
            yesterday = "ontem",
            dayAtTime = "{0} às {1}",
            dayMonth = "{0} {1}",
            playedOn = "Jogado em {0}",
            played = "Jogado {0}",
            justNow = "Agora mesmo",
            minutesAgo = "há {0} min",
            hoursAgo = "há {0} h",
            hourUnit = "h",
            minuteUnit = "min",
            lessThanMinute = "menos de um minuto",
            byteUnits = listOf("B", "KB", "MB", "GB", "TB"),
            decimalSeparator = ',',
        ),
    )

internal fun timeWords(language: String): TimeWords = TIME_WORDS[language.lowercase().substringBefore('-')] ?: ENGLISH_WORDS

private fun TimeWords.fill(template: String, first: Any, second: Any? = null): String =
    template.replace("{0}", first.toString()).replace("{1}", second?.toString().orEmpty())

fun parseInstant(value: String?): Instant? = value?.takeIf { it.isNotBlank() }?.let {
    // The server sometimes writes UTC dates without a zone ("2026-11-10T09:12:00").
    runCatching { Instant.parse(it) }.getOrElse { _ -> runCatching { Instant.parse(it + "Z") }.getOrNull() }
}

/** "8 Nov at 21:14" or "yesterday at 21:14", in the device's time zone and the interface language. */
fun formatDate(
    instant: Instant,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
    language: String = deviceLanguageCode(),
): String {
    val words = timeWords(language)
    val local = instant.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val time = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
    val day =
        when (today.toEpochDays() - local.date.toEpochDays()) {
            0L -> words.today

            1L -> words.yesterday

            else ->
                buildString {
                    append(words.fill(words.dayMonth, local.date.day, words.months[local.date.month.ordinal]))
                    if (local.date.year != today.year) append(' ').append(local.date.year)
                }
        }
    return words.fill(words.dayAtTime, day, time)
}

/** "Played today at 21:14", "Played on 8 Nov at 21:14". */
fun formatPlayedAt(
    instant: Instant,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
    language: String = deviceLanguageCode(),
): String {
    val date = formatDate(instant, now, zone, language)
    val words = timeWords(language)
    return words.fill(if (date.first().isDigit()) words.playedOn else words.played, date)
}

/** "Just now", "5 min ago", "3 h ago", then the date. */
fun formatRelative(
    instant: Instant,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
    language: String = deviceLanguageCode(),
): String {
    val words = timeWords(language)
    val elapsed = now - instant
    return when {
        elapsed < 60.seconds -> words.justNow
        elapsed < Duration.parse("1h") -> words.fill(words.minutesAgo, elapsed.inWholeMinutes)
        elapsed < Duration.parse("20h") -> words.fill(words.hoursAgo, elapsed.inWholeHours)
        else -> formatDate(instant, now, zone, language).replaceFirstChar { it.uppercase() }
    }
}

/** "3 h 20 min", "45 min", "less than a minute". */
fun formatPlayTime(seconds: Long, language: String = deviceLanguageCode()): String {
    val words = timeWords(language)
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        hours > 0 && minutes % 60 > 0 -> "$hours ${words.hourUnit} ${minutes % 60} ${words.minuteUnit}"
        hours > 0 -> "$hours ${words.hourUnit}"
        minutes > 0 -> "$minutes ${words.minuteUnit}"
        else -> words.lessThanMinute
    }
}

/** "1.5 MB" in English, "1,5 Mo" in French. */
fun formatBytes(bytes: Long, language: String = deviceLanguageCode()): String {
    val words = timeWords(language)
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < words.byteUnits.lastIndex) {
        value /= 1024
        unit++
    }
    val rounded = if (value >= 100 || unit == 0) value.toLong().toString() else ((value * 10).toLong() / 10.0).toString()
    return "${rounded.replace('.', words.decimalSeparator)} ${words.byteUnits[unit]}"
}
