package ovh.verbois.retrohub.ui.play

import ovh.verbois.retrohub.api.SUPPORTED_UI_LANGUAGES
import ovh.verbois.retrohub.api.uiLanguageCode

/**
 * Interface-language labels for the options the bundled cores expose in English. The core's own labels
 * are looked up by their normalized text, so they cannot be Compose resources; the translations live in
 * [CoreOptionTranslations] instead, in the interface languages. Unknown labels are made readable (no
 * underscores, sentence case) instead of being shown raw, and stay in the core's English.
 *
 * Every function takes the [language] to use, the interface language by default; tests pass it
 * explicitly.
 */
object CoreOptionText {
    fun pictureLabel(key: String, language: String = uiLanguageCode()): String = when (key) {
        "fceumm_palette" -> CoreOptionTranslations.label("color palette", language)
        "gambatte_gb_colorization" -> CoreOptionTranslations.label("colorization", language)
        "snes9x_overscan" -> CoreOptionTranslations.label("overscan", language)
        else -> label(key, "", language)
    }

    fun pictureValue(key: String, option: String, language: String = uiLanguageCode()): String = when {
        key == "gambatte_gb_colorization" && option == "internal" -> CoreOptionTranslations.value("original-green", language)
        key == "gambatte_gb_colorization" && option == "disabled" -> CoreOptionTranslations.value("black-and-white", language)
        else -> value(option, language)
    }

    fun pictureDescription(key: String, language: String = uiLanguageCode()): String? = when (key) {
        "fceumm_palette", "gambatte_gb_colorization", "snes9x_overscan" -> CoreOptionTranslations.description(key, language)
        else -> null
    }

    fun label(key: String, label: String, language: String = uiLanguageCode()): String {
        val raw = label.ifBlank { key }
        val normalized = raw.trim().lowercase().replace('_', ' ').replace(Regex("\\s+"), " ")
        CoreOptionTranslations.labelOrNull(normalized, language)?.let { return it }
        // Core prefixes such as "fceumm_" or "Core: " add nothing for the player.
        val stripped = normalized.substringAfter(": ").replace(Regex("^(fceumm|snes9x|gambatte|mgba|genesis plus gx|melonds|ppsspp|flycast|dolphin) "), "")
        CoreOptionTranslations.labelOrNull(stripped, language)?.let { return it }
        return readable(if (label.isBlank()) stripped else raw)
    }

    fun value(value: String, language: String = uiLanguageCode()): String {
        val normalized = value.trim().lowercase()
        CoreOptionTranslations.valueOrNull(normalized, language)?.let { return it }
        return if (normalized.contains('_') || normalized == value.trim()) readable(value) else value
    }

    private fun readable(text: String): String {
        val spaced = text.trim().replace('_', ' ').replace(Regex("\\s+"), " ")
        return spaced.replaceFirstChar { it.uppercase() }
    }
}

/**
 * The translated option names, one row per concept: the normalized core keys (separated by `/`), then the
 * text in each interface language, in the order of [SUPPORTED_UI_LANGUAGES] (en, fr, de, es, it, nl, pt).
 * A language the app is not translated into falls back to English.
 */
internal object CoreOptionTranslations {
    fun label(key: String, language: String): String = labelOrNull(key, language) ?: error("Unknown option label: $key")

    fun labelOrNull(key: String, language: String): String? = labels[key]?.pick(language)

    fun value(key: String, language: String): String = valueOrNull(key, language) ?: error("Unknown option value: $key")

    fun valueOrNull(key: String, language: String): String? = values[key]?.pick(language)

    fun description(key: String, language: String): String? = descriptions[key]?.pick(language)

    private fun List<String>.pick(language: String): String = getOrNull(SUPPORTED_UI_LANGUAGES.indexOf(language).coerceAtLeast(0)) ?: first()

    private fun table(rows: String): Map<String, List<String>> = buildMap {
        rows.trimIndent().lineSequence().filter { it.isNotBlank() }.forEach { row ->
            val cells = row.split(" | ").map { it.trim() }
            require(cells.size == SUPPORTED_UI_LANGUAGES.size + 1) { "Bad row: $row" }
            cells.first().split('/').forEach { put(it, cells.drop(1)) }
        }
    }

    private val labels = table(
        """
        aspect ratio | Aspect ratio | Format de l’image | Seitenverhältnis | Relación de aspecto | Proporzioni | Beeldverhouding | Proporção da imagem
        ntsc filter | NTSC filter | Filtre NTSC | NTSC-Filter | Filtro NTSC | Filtro NTSC | NTSC-filter | Filtro NTSC
        color palette/palette | Color palette | Palette de couleurs | Farbpalette | Paleta de colores | Tavolozza dei colori | Kleurenpalet | Paleta de cores
        colorization | Colorization | Colorisation | Colorierung | Colorización | Colorazione | Kleuring | Colorização
        region | Region | Région | Region | Región | Regione | Regio | Região
        system region/console region | Console region | Région de la console | Konsolenregion | Región de la consola | Regione della console | Consoleregio | Região do console
        language | Language | Langue | Sprache | Idioma | Lingua | Taal | Idioma
        system language | Console language | Langue de la console | Konsolensprache | Idioma de la consola | Lingua della console | Consoletaal | Idioma do console
        internal resolution | Internal resolution | Résolution interne | Interne Auflösung | Resolución interna | Risoluzione interna | Interne resolutie | Resolução interna
        rendering resolution | Rendering resolution | Résolution de rendu | Render-Auflösung | Resolución de renderizado | Risoluzione di rendering | Renderresolutie | Resolução de renderização
        resolution | Resolution | Résolution | Auflösung | Resolución | Risoluzione | Resolutie | Resolução
        frameskip/frame skip | Frame skip | Saut d’images | Bilder überspringen | Salto de fotogramas | Salto di fotogrammi | Frames overslaan | Pular quadros
        overclock/cpu overclock | CPU overclock | Accélération du processeur | Prozessor-Übertaktung | Overclock del procesador | Overclock del processore | Processor-overclock | Overclock do processador
        crop overscan | Crop borders | Rogner les bords | Ränder beschneiden | Recortar bordes | Ritaglia i bordi | Randen bijsnijden | Cortar as bordas
        overscan | Image borders | Bords de l’image | Bildränder | Bordes de la imagen | Bordi dell’immagine | Beeldranden | Bordas da imagem
        sound quality/audio quality | Sound quality | Qualité du son | Klangqualität | Calidad del sonido | Qualità audio | Geluidskwaliteit | Qualidade do som
        sound interpolation/audio interpolation | Sound smoothing | Lissage du son | Klanglättung | Suavizado del sonido | Smussamento audio | Geluidsafvlakking | Suavização do som
        turbo/turbo enable | Turbo | Turbo | Turbo | Turbo | Turbo | Turbo | Turbo
        no sprite limit | No sprite limit | Sans limite de sprites | Ohne Sprite-Limit | Sin límite de sprites | Senza limite di sprite | Geen spritelimiet | Sem limite de sprites
        sprite limit | Sprite limit | Limite de sprites | Sprite-Limit | Límite de sprites | Limite di sprite | Spritelimiet | Limite de sprites
        widescreen hack | Widescreen (hack) | Écran large (astuce) | Breitbild (Hack) | Pantalla panorámica (truco) | Widescreen (hack) | Breedbeeld (hack) | Widescreen (hack)
        widescreen | Widescreen | Écran large | Breitbild | Pantalla panorámica | Widescreen | Breedbeeld | Widescreen
        texture filtering | Texture filtering | Filtrage des textures | Texturfilterung | Filtrado de texturas | Filtro delle texture | Texturefiltering | Filtragem de texturas
        anisotropic filtering | Anisotropic filtering | Filtrage anisotrope | Anisotrope Filterung | Filtrado anisotrópico | Filtro anisotropico | Anisotrope filtering | Filtragem anisotrópica
        anti-aliasing | Anti-aliasing | Anticrénelage | Kantenglättung | Suavizado de bordes | Anti-aliasing | Anti-aliasing | Suavização de serrilhado
        dithering | Dithering | Tramage | Dithering | Tramado | Dithering | Dithering | Dithering
        vsync | Vertical sync | Synchronisation verticale | Vertikale Synchronisation | Sincronización vertical | Sincronizzazione verticale | Verticale synchronisatie | Sincronização vertical
        show lag frames | Show dropped frames | Afficher les images perdues | Verlorene Bilder anzeigen | Mostrar fotogramas perdidos | Mostra i fotogrammi persi | Gemiste beelden tonen | Mostrar quadros perdidos
        bios | BIOS | BIOS | BIOS | BIOS | BIOS | BIOS | BIOS
        boot logo | Boot logo | Logo de démarrage | Startlogo | Logotipo de arranque | Logo di avvio | Opstartlogo | Logotipo de inicialização
        skip bios | Skip BIOS | Passer le BIOS | BIOS überspringen | Omitir la BIOS | Salta il BIOS | BIOS overslaan | Pular a BIOS
        memory card | Memory card | Carte mémoire | Speicherkarte | Tarjeta de memoria | Memory card | Geheugenkaart | Cartão de memória
        rumble | Vibration | Vibrations | Vibration | Vibración | Vibrazione | Trillingen | Vibração
        analog | Analog | Analogique | Analog | Analógico | Analogico | Analoog | Analógico
        screen layout | Screen layout | Disposition des écrans | Bildschirmanordnung | Disposición de pantallas | Disposizione degli schermi | Schermindeling | Disposição das telas
        screen gap | Gap between screens | Espace entre les écrans | Abstand zwischen den Bildschirmen | Espacio entre pantallas | Spazio tra gli schermi | Ruimte tussen de schermen | Espaço entre as telas
        renderer | Renderer | Moteur de rendu | Renderer | Motor de renderizado | Motore di rendering | Renderer | Motor de renderização
        game speed | Game speed | Vitesse du jeu | Spielgeschwindigkeit | Velocidad del juego | Velocità di gioco | Spelsnelheid | Velocidade do jogo
        zapper | Zapper gun | Pistolet Zapper | Zapper-Pistole | Pistola Zapper | Pistola Zapper | Zapper-pistool | Pistola Zapper
        """,
    )

    private val values = table(
        """
        enabled/on/true | Enabled | Activé | Aktiviert | Activado | Attivato | Ingeschakeld | Ativado
        disabled/off/false | Disabled | Désactivé | Deaktiviert | Desactivado | Disattivato | Uitgeschakeld | Desativado
        default | Default | Par défaut | Standard | Predeterminado | Predefinito | Standaard | Padrão
        auto/automatic | Automatic | Automatique | Automatisch | Automático | Automatico | Automatisch | Automático
        none | None | Aucun | Keine | Ninguno | Nessuno | Geen | Nenhum
        low | Low | Basse | Niedrig | Baja | Bassa | Laag | Baixa
        medium | Medium | Moyenne | Mittel | Media | Media | Gemiddeld | Média
        high | High | Haute | Hoch | Alta | Alta | Hoog | Alta
        native | Native | Native | Nativ | Nativa | Nativa | Native | Nativa
        japan | Japan | Japon | Japan | Japón | Giappone | Japan | Japão
        europe | Europe | Europe | Europa | Europa | Europa | Europa | Europa
        usa/us | United States | États-Unis | USA | Estados Unidos | Stati Uniti | Verenigde Staten | Estados Unidos
        english | English | Anglais | Englisch | Inglés | Inglese | Engels | Inglês
        french | French | Français | Französisch | Francés | Francese | Frans | Francês
        japanese | Japanese | Japonais | Japanisch | Japonés | Giapponese | Japans | Japonês
        german | German | Allemand | Deutsch | Alemán | Tedesco | Duits | Alemão
        spanish | Spanish | Espagnol | Spanisch | Español | Spagnolo | Spaans | Espanhol
        italian | Italian | Italien | Italienisch | Italiano | Italiano | Italiaans | Italiano
        linear | Linear | Linéaire | Linear | Lineal | Lineare | Lineair | Linear
        nearest | Sharp pixels | Pixels nets | Scharfe Pixel | Píxeles nítidos | Pixel nitidi | Scherpe pixels | Pixels nítidos
        bilinear | Bilinear | Bilinéaire | Bilinear | Bilineal | Bilineare | Bilineair | Bilinear
        composite | Composite | Composite | Composite | Compuesto | Composito | Composiet | Composto
        rgb | RGB | RVB | RGB | RGB | RGB | RGB | RGB
        s-video | S-Video | S-Vidéo | S-Video | S-Video | S-Video | S-Video | S-Video
        monochrome | Monochrome | Monochrome | Monochrom | Monocromo | Monocromatico | Monochroom | Monocromático
        unsaturated-final | Soft colors | Couleurs douces | Sanfte Farben | Colores suaves | Colori tenui | Zachte kleuren | Cores suaves
        fast | Fast | Rapide | Schnell | Rápido | Veloce | Snel | Rápido
        accurate | Accurate | Précis | Präzise | Preciso | Preciso | Nauwkeurig | Preciso
        original-green | Original green | Vert d’origine | Originalgrün | Verde original | Verde originale | Originele groentint | Verde original
        black-and-white | Black and white | Noir et blanc | Schwarzweiß | Blanco y negro | Bianco e nero | Zwart-wit | Preto e branco
        """,
    )

    private val descriptions = table(
        """
        fceumm_palette | Changes the game colors. | Change les couleurs du jeu. | Ändert die Farben des Spiels. | Cambia los colores del juego. | Cambia i colori del gioco. | Verandert de kleuren van het spel. | Muda as cores do jogo.
        gambatte_gb_colorization | Chooses the colors of monochrome games. | Choisit les couleurs des jeux monochromes. | Legt die Farben einfarbiger Spiele fest. | Elige los colores de los juegos monocromos. | Sceglie i colori dei giochi monocromatici. | Kiest de kleuren van monochrome spellen. | Escolhe as cores dos jogos monocromáticos.
        snes9x_overscan | Shows or hides the video borders. | Affiche ou masque les bords vidéo. | Zeigt die Videoränder an oder blendet sie aus. | Muestra u oculta los bordes de vídeo. | Mostra o nasconde i bordi video. | Toont of verbergt de videoranden. | Mostra ou oculta as bordas do vídeo.
        """,
    )
}
