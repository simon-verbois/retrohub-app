package ovh.verbois.retrohub.emulation

/** Options de la console émulée, lorsqu'elles existent dans le cœur embarqué. */
internal object CoreLocale {
    private val languageKeys = mapOf(
        "melonds" to "melonds_language",
        "azahar" to "citra_language_value",
        "dolphin" to "dolphin_language",
        "ppsspp" to "ppsspp_language",
        "flycast" to "reicast_language",
    )

    private data class RegionOption(val key: String, val auto: String, val europe: String, val usa: String, val japan: String) {
        fun value(region: Region): String = when (region) {
            Region.AUTO -> auto
            Region.EUROPE -> europe
            Region.USA -> usa
            Region.JAPAN -> japan
        }
    }

    private val regionOptions = mapOf(
        "fceumm" to RegionOption("fceumm_region", "Auto", "PAL", "NTSC", "NTSC"),
        "snes9x" to RegionOption("snes9x_region", "auto", "pal", "ntsc", "ntsc"),
        "genesis_plus_gx" to RegionOption("genesis_plus_gx_region_detect", "auto", "pal", "ntsc-u", "ntsc-j"),
        "pcsx_rearmed" to RegionOption("pcsx_rearmed_region", "auto", "PAL", "NTSC", "NTSC"),
        "swanstation" to RegionOption("swanstation_Console_Region", "Auto", "PAL", "NTSC-U", "NTSC-J"),
        "azahar" to RegionOption("citra_region_value", "Auto", "Europe", "USA", "Japan"),
        "flycast" to RegionOption("reicast_region", "Default", "Europe", "USA", "Japan"),
    )

    private const val DS_FIRMWARE_SETTINGS = "melonds_use_fw_settings"
    private val keys = languageKeys.values.toSet() + regionOptions.values.map { it.key } + DS_FIRMWARE_SETTINGS

    fun manages(key: String): Boolean = key in keys

    fun options(core: String, settings: AppSettings): Map<String, String> = buildMap {
        languageKeys[core]?.let { key ->
            val french = settings.effectiveGameLanguage() == GameLanguage.FRENCH
            val value = if (core == "dolphin") {
                if (french) "3" else "1"
            } else {
                if (french) "French" else "English"
            }
            put(key, value)
        }
        if (core == "melonds") put(DS_FIRMWARE_SETTINGS, "disabled")
        regionOptions[core]?.let { put(it.key, it.value(settings.gameRegion)) }
    }
}
