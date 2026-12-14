package ovh.verbois.retrohub.ui

import ovh.verbois.retrohub.ui.play.CoreOptionText
import kotlin.test.Test
import kotlin.test.assertEquals

class CoreOptionTextTest {
    @Test
    fun knownCoreLabelsAndValuesAreTranslated() {
        assertEquals("Aspect ratio", CoreOptionText.label("fceumm_aspect", "Aspect Ratio", "en"))
        assertEquals("Format de l’image", CoreOptionText.label("fceumm_aspect", "Aspect Ratio", "fr"))
        assertEquals("Filtre NTSC", CoreOptionText.label("fceumm_ntsc_filter", "NTSC Filter", "fr"))
        assertEquals("Farbpalette", CoreOptionText.label("fceumm_palette", "Color Palette", "de"))
        assertEquals("Désactivé", CoreOptionText.value("disabled", "fr"))
        assertEquals("Predeterminado", CoreOptionText.value("default", "es"))
        assertEquals("Ingeschakeld", CoreOptionText.value("ON", "nl"))
    }

    @Test
    fun anUntranslatedLanguageFallsBackToEnglish() {
        assertEquals("Disabled", CoreOptionText.value("disabled", "ja"))
        assertEquals("Black and white", CoreOptionText.pictureValue("gambatte_gb_colorization", "disabled", "ja"))
    }

    @Test
    fun pictureOptionsHaveTextInEveryLanguage() {
        for (language in listOf("en", "fr", "de", "es", "it", "nl", "pt")) {
            for (key in listOf("fceumm_palette", "gambatte_gb_colorization", "snes9x_overscan")) {
                assert(CoreOptionText.pictureLabel(key, language).isNotBlank())
                assert(CoreOptionText.pictureDescription(key, language)!!.isNotBlank())
            }
        }
    }

    @Test
    fun unknownTextIsMadeReadableWithoutBeingInvented() {
        assertEquals("Some new option", CoreOptionText.label("fceumm_some_new_option", "", "fr"))
        assertEquals("Custom thing", CoreOptionText.label("x", "custom_thing", "de"))
        assertEquals("4:3", CoreOptionText.value("4:3", "fr"))
        assertEquals("2x native", CoreOptionText.value("2x_native", "fr").lowercase())
    }
}
