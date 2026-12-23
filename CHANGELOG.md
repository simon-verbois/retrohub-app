# Changelog

What's new in the RetroHub app, written from the player's point of view.

<!--
Every visible change adds its note in the same commit, under the Unreleased heading.
Sections, in order: Added, Changed, Fixed, Removed, Internal (when needed). One bullet per
change, in plain text. Never rewrite the notes of a published version.
-->

## [Unreleased]

## [2026.52.3] - 2026-12-23

### Changed

- "Graphics API" on Auto now uses Vulkan for every console that supports it (GameCube, PlayStation 2, Nintendo 3DS and PSP), not only the GameCube. If Vulkan is missing on the phone or a game cannot start with it, the game goes back to OpenGL by itself. A choice made in the console's advanced settings is kept.
- The landscape Mods page shows the whole load order at once: one line per mod (handle, rank when it is on, name, tick) on the left, and on the right the versions of the focused mod, the lines that name whose files it replaces and who replaces its files (for example “Replaces 2 files of SingleScreen”), Apply. The previous combinations and the other actions are in Options (Y), which replaces the two tabs. About six mods fit instead of two.
- Landscape pages start closer to the camera: the side margin is no longer added to the room the camera cutout already takes.

### Internal

- Dead code removed: unused icons, theme colours, console maker names, three unused texts, and helper functions only tests used.

## [2026.52.2] - 2026-12-22

### Internal

- The release checks that the locked emulator cores are in the local cache instead of asking the libretro buildbot, which only keeps its latest nightly, and the build image takes them from that cache. Version 2026.52.1 was not published: its build was stopped by the public-source audit, so 2026.52.2 carries its changes.

## [2026.52.1] - 2026-12-22

### Added

- Mods now have a load order: drag a mod by its handle (on a controller, press A on the handle, move with up and down, press A again) to put it where you want. When two ticked mods bring the same texture or file, the lower one wins, and a tag shows which mods replace or are replaced. The tick to switch a mod on or off is now on the right. The game's program (the code patch and its header) goes as a whole to the lowest mod that brings one, like copying a pack over another: HD textures placed after SingleScreen uses its own build of the patch, and the tag shows how many files it replaces. Needs a server that supports the load order and the program order.
- Bug reports sent while a game is running now carry its performance figures (frames, audio, temperature), when the server accepts them.

### Changed

- When ticked mods cannot work together (same file, same folder or same game program), the message now names them, for example “SingleScreen + HD textures replace the same file”, so you know which one to untick.

## [2026.51.6] - 2026-12-15

### Added

- Settings can now be set for one game, on top of its console: the game's options have a new Game settings page with the same choices as the console's (screen layout, picture, controls, emulator, advanced options). Only what you change applies to that game, everything else follows the console, and one button gives the console's settings back. A touch layout or core option changed while playing goes to the game when it already sets that value, otherwise to the console as before.

### Changed

- The Mods page of the landscape interface is redesigned for the handheld layout: the cover, the number of active mods and the Apply and Options buttons stay on the left, the mods sit on a card on the right, and the occasional actions (refresh, reinstall, switch everything off, server profile) moved into an Options panel (Y). Press Start on an installed mod that is switched off to remove it, and the previous profiles are a second tab (LB/RB). Errors show as a banner above the list.

## [2026.51.5] - 2026-12-15

### Changed

- The mods of a game are now a checklist: tick several mods at once, then apply the whole selection in one step. Unticking a mod also unticks the mods that need it, and the explanatory lines under each version are gone.
- Before applying a set of mods that changes the gameplay, the confirmation now says whether you pick up the progress you already made with that combination or start a new one.

### Fixed

- On the home, after moving right, a press on Left (and the reverse) sometimes did nothing and a second press was needed: the cover that became selected could not take the controller focus yet, so the next press was spent getting it back. Quick taps in both directions now move one game each.

### Internal

- A new home navigation test runs with real animations: quick taps right then left, on the games and on the categories, must each move one step and keep the focus. The navigation tests that run with animations off could not see this bug.

## [2026.51.4] - 2026-12-14

### Added

- Navigation sounds in the app's own style (short chiptune blips): moving the selection, confirming, going back and changing tab or section.

### Changed

- Each console now has three performance levels (low, medium, high) set from your phone and your performance profile. They choose the image resolution and a few costly options, and a powerful phone in Quality mode renders GameCube games at 3x.
- The app learns from your games on the Vulkan renderer: if a console ran too close to its frame time or the sound stuttered, it starts one level lower next time, and comes back up when there is room to spare. A resolution you picked yourself is never changed.
- Bug reports are more complete and better organised: the phone, its display and audio outputs, the game's settings, the GPU, then one line of figures every ten seconds (frame rate, frame pacing, audio underruns, heat, battery, memory), then the journal with time stamps. The three parts have their own room, so a noisy core cannot push the others out.
- A report made while a game is running no longer says the game failed to start.

### Fixed

- The "Navigation sounds" setting played nothing on phones where the system touch sounds are off. The sounds no longer depend on that system setting and follow the media volume.
- Games on the Vulkan renderer (GameCube) could crackle when the sound ran dry: the sound now fades out and back in around a gap instead of cutting, and waits for a little sound before it resumes.
- Games on the Vulkan renderer could stutter on phones whose display is rotated against its panel: every frame was shown with a swapchain rebuilt, stalling the GPU each time. On the test emulator the PSP cube went from 53 to 60 images per second and from 18 to 3 sound gaps in 10 seconds.
- PSP games on the Vulkan renderer crashed the app on some GPUs: the renderer now gives the core the Vulkan 1.1 functions it calls, and closes the core in the order it expects.
- Reports of a Vulkan game contained none of the renderer's or the core's messages, and named the GPU "Vulkan" and the renderer "OpenGL ES". They now carry the real GPU name, the renderer in use and those messages.

### Internal

- Native test of the audio ring (`scripts/test.sh native`) and an instrumented test of a running game's report.
- Debug builds list every core option with its values and accept `core-options-override.txt` to try settings on a phone.

## [2026.51.3] - 2026-12-14

### Added

- Vulkan rendering for GameCube, PlayStation 2, Nintendo 3DS and PSP games. In the console's advanced settings, "Graphics API" offers Auto, OpenGL and Vulkan.

### Changed

- "Langue et région" no longer shows explanatory sentences under its settings, and the game language value fits on one line.

### Fixed

- GameCube games such as Zelda: The Wind Waker no longer show a black screen with sound on phones whose OpenGL driver draws nothing (Galaxy S25, Android 17). Auto now uses Vulkan for GameCube, and goes back to OpenGL on its own if Vulkan cannot start.
- In the console settings, Up and Down now move straight to the control above or below (the console grid, the three touch-layout cards…) instead of visiting every control of a row.
- In the console settings, the selected row no longer slides under the hint bar at the bottom of the screen.
- In the console settings, pressing Up on the first setting of a section no longer jumps back into the section list.

### Internal

- A native Vulkan libretro frontend (`app/src/main/cpp/vk_host.cpp`, `VulkanEngine`) runs the cores that support it next to LibretroDroid, which stays the OpenGL path.

## [2026.51.2] - 2026-12-14

### Fixed

- The console name under a game cover is no longer cut off when the last-played date is long (German, Dutch); the date is shortened instead.

## [2026.51.1] - 2026-12-14

### Added

- The interface is available in seven languages: English, French, German, Spanish, Italian, Dutch and Portuguese. It follows the phone's language, and a new "Interface language" choice at the top of "Langue et région" switches it without leaving the app.

### Changed

- Messages that come from the server (errors, maintenance, conflicts) now follow the app's language.
- The "Privilégier les versions françaises" switch is gone from the account settings. The language of the games is now chosen in "Langue et région" and follows the phone's language by default: the store lists the games with a version in that language first, and the download picks that version when a game has several. The account's `prefer_french` preference is no longer read or written.

### Removed

- The "Selon le compte" game language choice, replaced by "Selon le téléphone".

### Internal

- All interface text moved to Compose and Android string resources (one file per area, `values-<language>/`), and a JVM test checks that every language has the same keys and placeholders. Code comments, logs and documentation are in English. The instrumented and end-to-end runs set the app language to French.
- The API client sends `Accept-Language` with the interface language on every request; the JVM tests run with an English locale.

## [2026.50.14] - 2026-12-13

### Changed

- The store page of a console no longer shows the "Tous", "Sur le serveur" and "Sur l’appareil" tabs: it lists the whole catalogue of that console. The general store keeps them.
- The game is no longer saved every minute, which made it stutter (about half a second on PS2, 3DS and PSP). It is now saved when you leave it: back to the Android home screen, switch to another app, lock the screen, a call, and when you quit the game. The "Sauvegarde automatique" interval setting is removed. Leaving the game for the home screen also queues one sync (only when a save changed), so the game can continue on the web without quitting it.

### Fixed

- Settings: coming back from a page opened from a setting (a console, its advanced options or controller buttons, the changelog, mods) puts the cursor back on the setting that opened it, instead of on the first one or on the section list.
- Store: coming back from a game page to the catalogue of a console (or the whole store) puts the cursor back on the same game, even far down the list: the pages already scrolled through are loaded again before the page shows, the list scrolls to that game, and a refresh in the background no longer sends the list back to the top.
- Pad navigation: pressing Left or Right on a D-pad that also reports a diagonal no longer counts the vertical contact as a press, which could switch rows (games, categories) so that a second press was needed to move.
- Saving when you leave the game is lighter: the game only stops for the capture of the state, and the sound is no longer cut. The state is captured straight into a reused native buffer (a few milliseconds instead of tens), and the copy of the cards, the ZIP, the checksums and the write happen in the background. Cards and save folders are only archived again when they changed.
- PSP: the automatic save of the in-game save no longer fails (with the « La sauvegarde n’a pas pu être copiée » message) because of the `.nomedia` file PPSSPP drops next to the save folders.
- Automatic save: an older save can no longer replace a newer one, a cancelled or failed write keeps the last valid file, and loading the automatic slot waits for the write in progress.

### Internal

- Automatic save timings: each save logs its durations under the `RetroHubSave` tag (`adb logcat -s RetroHubSave`), and `AutoSaveStutterTest` / `StateCaptureBenchmarkTest` measure the longest gap between two frames around a save on a real core.
- Releases: `release.sh` checks first that the libretro buildbot still serves the cores of `cores.lock` (`fetch-cores.sh --check`), and the CI image now holds the locked cores, the Gradle distribution and the dependencies, so a build no longer depends on the runner's lost action cache or on the buildbot.

## [2026.50.13] - 2026-12-13

### Changed

- Update the PCSX ReARMed, PPSSPP, Azahar and ARMSX2 cores, and the Dolphin and PPSSPP system files, to the latest nightlies.
- Store (landscape): the game grids of the Catalogue page, the console pages and the search show 5 covers across instead of 6, so they are bigger.
- Game page from the store: bigger cover, a wider description (up to five lines) and a row of tiles under it (console, year, genre, languages, versions) for a game that is not on the phone yet, instead of an empty lower half.
- Control center: the « Dernière partie » card is gone. The synchronization status is now a dot on the profile picture, replacing the Synchronisation button. The Téléchargements panel lists the downloads running on the server, then, under a separator, the ones of the phone: running, failed (with the reason) and finished. A button on the right clears the finished ones.

- Portrait: the profile picture now opens a full-screen Profil page instead of the small menu. It shows the account with its synchronization status, the play time (total and most played games), the saves (synchronization, saves to choose, games with saves) and the links to the account, security, settings, consoles and storage.

### Fixed

- Search (Y): on the Catalogue of the home it now opens the whole catalogue on its search field, instead of searching only the games of the account.
- Store page, finger scroll: rows no longer vanish whole when they touch the top edge, and the titles no longer flicker. What leaves the top fades out softly, and only the first screenful of covers rises in.
- Catalogue page: each console card now opens its own page, titled « Catalogue » followed by the console (« Catalogue PlayStation ») and without the console filter, instead of the same full catalogue every time.
- Home: moving left through the covers is as fast as moving right (the previous cover no longer fades in), and holding a direction repeats sooner and faster.

### Removed

- Catalogue page: the « Tout voir » card in the row of consoles; the whole library is already listed below it.
- Control center: the Notifications, Synchronisation, Manette and Son buttons, and the notification card. A finished or failed download now shows in the Téléchargements panel instead of a notification.
- Portrait profile menu: the Manette shortcut and the Synchroniser button.

## [2026.50.11] - 2026-12-12

### Changed

- Update the PCSX ReARMed, Flycast, PPSSPP, Azahar and ARMSX2 cores, and the Dolphin and PPSSPP system files, to the latest nightlies.

## [2026.50.10] - 2026-12-12

### Changed

- The home always uses the whole screen, camera cutout included: the « Utiliser tout l’écran » setting is gone. The console row and the covers run to both screen edges and show part of the next chip on each side, instead of fading out before a margin. In game, the image also fills the screen and only the controls stay clear of the cutout.
- Catalogue of the home: the console cards and the grid reach both screen edges, the last console card now shows whole when selected, no slice of a row stays under the header while scrolling, and the grid runs down to the bottom edge behind the hint buttons like the other pages.
- Game page: an error message is now a framed red notice on its own line, and the cover no longer moves when it appears (it stays at the top).

## [2026.50.9] - 2026-12-11

### Changed

- Catalogue of the home: below the first row the selection keeps its place on the screen and the games scroll under it, as in the Catalogue.

- The moon of the sky no longer has a checkered halo around it.
- The header shows the controller only when Android reports its battery level; without one, the icon alone is gone.

### Fixed

- GameCube: Dolphin no longer closes with an out-of-memory error when it resumes or saves its automatic state. Large saved states are now read and written without being copied several times in memory, and the app may use more memory.
- Catalogue: with a controller, the selected row no longer creeps up under the header a little more at each press of Down and ends up cut off. It stays on the same row of the screen, including with fast presses and when going back up.

## [2026.50.8] - 2026-12-11

### Fixed

- Updating from GitHub: the Install button opens the system installer again instead of failing with "L’installation n’a pas pu démarrer".
- The release notes of an available update are shown as a readable list, and the update button goes under the message on narrow screens.

## [2026.50.7] - 2026-12-11

### Changed

- In landscape, the in-game menu is now the control-center band: round icons at the bottom of the dimmed game, with the label above the focused one. Save, load, controls, screens and cheats open as a panel above their icon, and nothing else shows above the icons. Portrait keeps its card.
- The moon of the sky is always a full pixel-art moon, whatever the date.
- Catalogue of the home: the page stays still while the selection moves between the rows in view, and only scrolls when it reaches the bottom to load more games; going back to the first row locks the grid on its title again.
- Update the PCSX ReARMed, PPSSPP, Azahar and ARMSX2 cores, and the Dolphin and PPSSPP system files, to the latest nightlies.

### Fixed

- Catalogue of the home: coming back from a game or a console, the focus lands on the exact card or game it left, instead of the last console card.
- Games show the white selection frame when focused with the controller.

## [2026.50.5] - 2026-12-11

### Added

- New pixel-art sky as the animated background: a real sun and moon (with its phase) follow your time zone and the season, so winter evenings turn to night around 17:00 and summer ones much later, over a city skyline whose windows light up at night. Daytime is a true azure blue.
- « Ciel » in Appearance: Automatique follows the time of day, or force Jour or Nuit.

### Changed

- The button hints (A, B, Y…) are now shown by default, with or without a controller; « Aides de boutons » in the settings can still hide them.
- Landscape Catalogue: the search field and the Filtres button are gone from the header and the LB RB label from the tabs. Y opens a panel on its search field, Start on its filters, and the hint bar names LB RB.
- Landscape: games show their name over the cover with the controller too, not only with touch.
- When the update is already downloaded, the About page offers to install it without downloading it again (after a failed install, a missing permission or a restart).

### Removed

- The blurred game-art layer behind the animated background, and the opaque blue gradient behind the first-launch screens.

### Fixed

- Landscape pages (Catalogue, settings, search, panels) no longer end in a hard line above the hint bar: the content runs under it to the screen edge and only keeps room at its end.
- Catalogue of the home: going down from the console cards with the controller now scrolls the grid up to « Tous les jeux », aligned like a swipe leaves it.
- The white focus frame is no longer cut at the edge of scrolling rows and lists (Catalogue console cards, settings, control center, portrait tabs).
- On the home screen, the chosen console keeps a cyan frame instead of staying white once the focus moves down to the games, so white always means focus.
- In the landscape settings, lines that are not options (version, licences, account, sync status, empty lists) are now dimmed and grouped away from the options, so they no longer look like rows the controller skips.
- In the landscape settings, Up and Down no longer jump from one column to the other: the list and the settings stay separate, and only Left and Right switch between them.
- The in-app update button no longer crashes the app: an installer that cannot start now shows a message to retry, and the downloaded file is kept.

## [2026.50.4] - 2026-12-10

### Internal

- Updated the Dolphin, Mupen64Plus-Next and PPSSPP cores (and their system assets) to the latest nightlies; the previous lock no longer matched the buildbot, which broke the release build.

## [2026.50.3] - 2026-12-10

### Changed

- After a crash, the report dialog now offers sending the report to your server first, and that button has the focus. Sharing it as a text file stays available below. The server's capabilities are loaded when the dialog opens, so sending is offered even right after launch.
- Settings (landscape): Right from a section always lands on its first setting and Left returns to the current section, instead of jumping to the nearest row. Each section opens scrolled to the top.
- The visible consoles are chosen from the Consoles settings page, above the per-console list, as a grid of equal tiles that is easy to move through. They no longer sit in Appearance.
- Catalogue page of the home: the category chips rise and fade out instead of staying in the header, and the console cards no longer show how many games are on the device.
- Catalogue grids (landscape) work like a PlayStation library: the selection stays on the same row and the games scroll under it; it only moves down when the end is reached.
- Opening a console from the Catalogue, or any page, is smoother: the page rises over a home that steps back.

### Fixed

- Settings (landscape): after a touch or a screenshot, the next button press no longer sends the focus back to the first section.
- Catalogue: the games are fetched as soon as the Catalogue chip rests, and a console's first games are fetched while its card is selected, so pages open already filled. Empty covers hold the place of pages still loading, and new covers rise into place.
- Catalogue: the next page is requested earlier while scrolling, so the end of the list rarely shows a gap.

### Internal

- Problem reports keep the uncaught exception of a game crash even if the report itself cannot be written, and add the Android exit description.

## [2026.50.2] - 2026-12-09

### Changed

- Emulators updated to the latest libretro builds (all consoles), with the Dolphin and PPSSPP system files. The previous version 2026.50.1 was never published: the update system and the Catalogue, home and menu rework described below first ship in this release.

## [2026.50.1] - 2026-12-09

### Added

- Automatic updates for the version installed from GitHub (Android). At launch RetroHub looks for a newer release and offers it once per version; About has a new Updates section to check on demand, read the notes, download the APK, verify its SHA-256 and open the system installer (Android first asks you to allow RetroHub to install apps). The launch check can be turned off there. Other builds do not contain this feature. The first release that includes it has to be installed by hand.

### Changed

- The whole interface uses the Departure Mono pixel font, with the wordmark redrawn in it and a cyan dot.
- Loading shows a ring of pixels that jumps around instead of a smooth spinner.
- Progress bars are made of whole blocks.
- Empty lists (search, catalogue, recent games) show a small game cartridge.
- The TV banner and the website icon are drawn from the launcher icon, with the pixel wordmark.
- The landscape home has one left margin shared by the wordmark, the consoles, the section title and the covers. The consoles are pixel chips (the selected one is a white plaque with a spark that never moves: the row slides under it), the section title (« NINTENDO 3DS · 11 JEUX ») sits above a row of four covers without text, and the selected game's details are in a framed panel on the right with the same top and bottom as the selected cover. The panel has no button: the cover plays, downloads or opens the options. Up and Down switch between the chips and the covers, Left and Right move inside the row.
- The blurred game art behind the home is dimmer.
- The landscape Catalogue is a page that opens under the categories when you press Down on it: the consoles shrink beside the wordmark, a row of console cards (« Tout voir » first) sits above the whole library; a card opens the catalogue filtered on that console, a cover opens its game, Up and B go back.
- In game, the two small buttons (menu and fast forward) are pixel-styled, disappear after 5 seconds and come back with a tap outside the controls, or on the top screen of a two-screen console.
- Controller hints (landscape, first launch and setup) are floating bubbles over the screen instead of a bar with a background, so nothing is hidden behind them.
- The landscape home no longer has search and profile buttons at the top: search is Y and the menu is the Guide button, in the controller bar. Up stops on the categories.
- New blue identity: the sky is a cobalt to deep blue gradient (darker at night), with ink-blue panels and white focus.
- Covers, buttons, chips and dialogs have pixel-stepped corners; covers and buttons get a dark outline and a hard shadow.
- The background waves are stair-stepped and tinted blue, and a faint orbit crosses the home screen.

### Fixed

- The status dots of the control center (synchronization, controller, counters) are no longer cut by the round icon.
- The control center always opens on its first icon, even when cards are shown above.

### Internal

- Text sizes snap to a whole number of screen pixels per font pixel (`ui/theme/PixelType.kt`); the Manrope fonts are no longer bundled in the app.
- `docs/brand/gen_assets.py` regenerates the website icon and the TV banner from the launcher icon vectors.

## [2026.49.1] - 2026-11-30

### Added

- Each console has an Advanced Settings page for useful image, frame skipping, and fast-forward controls.

### Changed

- Every console has Original and Modern presets under Visual Experience, with Modern tuned for the core and device.
- App, console, and game settings explain what each control does in a short description.
- In-game picture controls offer a short selection of the useful options.
- Set the game language and console region once for all compatible emulators.
- Landscape home starts on Recent, with Catalogue to its left and Favorites and consoles to its right.
- RetroHub has a new Android launcher icon and a custom wordmark on the landscape home.

### Fixed

- The selected cover's release year and play time appear with its title and action on the landscape home.
- The controller battery percentage appears even when another device update arrives during the battery reading.
- The landscape home wordmark aligns with the screen edge when Use full screen is enabled.
- The landscape home header no longer takes controller focus from an open menu.

## [2026.48.1] - 2026-11-24

### Added

- In-game menu: add a cheat code without leaving the game.
- Landscape control center: the Guide button (or the avatar) opens a band at the bottom of the screen with the last game, running downloads, save conflicts and notifications, and quick access to the account, synchronization, controller, sound, settings and quitting.
- Landscape home: a « Récents » column with the last games played comes first, and favorites show a heart.

### Changed

- Landscape: the whole interface is drawn a little smaller on short phone screens, so menus, the game page and the settings sections fit without scrolling (touch controls in a game keep their size).
- Landscape game page: everything fits on one screen; the game's options are a row of tiles (saves, cheats, rotation, new game, delete…) showing their current value, each opening a side panel or acting directly, and the hint bar names what A does on the focused control.
- Landscape header and control center: round icons have no text until focused, then turn into a white disc with a short label (« Rechercher », « Compte », « Téléchargements »…).
- Landscape control center: a compact row of icons centred over the home instead of a dark band, labels above the icons, panels opening right above their icon, and Down from the cards always starts on « Accueil ».
- Landscape catalogue and search: tiles show only the cover; the focused game shows its name and console over it.
- Landscape tabs (catalogue): moving onto a tab switches the content at once, the current tab is bold, and Up from the grid returns to the current tab.
- Landscape home: the background takes the focused game's art once the focus rests, and « Catalogue » previews how many games it holds with a few covers.
- Landscape first launch and setup: a hint bar shows the controller buttons, the QR code scanner sits beside the login tabs, and the keyboard's « Next » goes on typing in the following field.
- Landscape: holding a direction in the catalogue and search grids speeds up like on the home.
- In-game: the area around the camera cutout takes the color of the side panels instead of black, and touch buttons have white labels with a stronger colored ring.
- Landscape settings: the console list shows each console's icon and only states you can act on (hidden, customized, unavailable); emulator names stay inside each console's page.
- « Orientation en jeu » has its own icon.
- Landscape search (Y): full screen over the dimmed home, with the matching games as tiles that open their game page.
- Landscape confirmations: a compact window whose buttons show their controller button (B cancel, A confirm), the destructive action in red and the focus on the safe one.
- Landscape messages appear as notifications at the top right and stay in the control center.
- Landscape first launch: fields open the keyboard only with A (or a tap), the keyboard's action or Back ends typing, and the login card fits the screen with fewer explanations.
- Landscape setup: choices use the console look, the focus starts on the current choice, and Start continues.
- The notification permission is asked when the first download starts, not on arrival.
- Setup: each performance profile has its own icon.
- In-game menu (landscape): the focused action turns white, returning from a page puts the focus back on the action you used, « Touches de la console » opens in the same window as the other pages, and « Charger une partie » only lists saved games.
- In-game menu: emulator options are shown in French (« Format de l’image », « Désactivé »…), picture options are only under « Image et écrans », and each action has its own icon.
- Landscape game page: a big cover, the game's facts and one big main action (play, resume or download, with the progress inside the button), then favorites, version and the game's options (saves, cheats, picture) on the same page. It also works offline for games on the device.
- Landscape home: Start opens the game's options in a panel sliding in from the right, with « Fiche du jeu » to open the game page.
- Landscape: a game with a single version downloads without a confirmation.
- Landscape settings: sections on the left and their settings on the right, like a PS5. Every row has the same look; switches toggle with A, choices open a centered list with a check, sliders change with left and right.
- Landscape: the focused control turns white instead of being outlined, and a chosen value keeps a cyan check, so selection and focus no longer look alike.
- Landscape catalogue: a full-screen library with Tous / Sur le serveur / Sur l'appareil tabs (LB/RB), a six-column grid that loads more games as you scroll, a check on games already on the device, and filters and sorting in a side panel (Start).
- Landscape home: the Favoris column only appears once a game is a favorite, and the app opens on Récents (or the catalogue).
- Landscape: tools, catalogue and settings open as full-screen pages instead of a side panel, and a hint bar at the bottom shows what each controller button does (tap a hint to perform it).

### Fixed

- Landscape game page: the focus no longer slips under the hint bar onto options you cannot see, and closing a panel returns to the tile that opened it.
- Typing in a field now continues after the existing text instead of before it.
- First launch: Up from the first field returns to the Code / Mot de passe tabs instead of « Changer »; the last setup step focuses « Découvrir ma bibliothèque » instead of « Retour ».
- In-game menu (landscape): a page opens on its first choice instead of the back button, and the quit, restart and overwrite confirmations use the console window with A and B.
- « Récents » and « Joués récemment » include games played on this device that the server has not counted yet (offline or very short sessions); the search no longer titles unplayed games « Joués récemment ».
- Landscape: the focus comes back after a system window (such as the notification permission) closes.
- 3DS mods whose code patch ships an extended header (exheader.bin), such as SingleScreen or the OOT3D 4K pack, install again instead of being refused as unsupported; the file goes beside the exefs folder, where Azahar reads it.
- 3DS mods: an extended header from one mod can no longer be combined with another mod's code change; the app asks to disable one of them instead of starting a game that could crash.
- Landscape: Up from the home reaches the header again, settings opened on a section keep that section, sub-pages of the settings focus their first control, and the hint bar no longer covers results while the keyboard is open.
- Storage: the usage bar shows distinct colors for games, saves and system files, matching its legend.
- First launch: Escape or Back while typing no longer jumps back to the server step and loses the account and password.
- In-game: no focus ring stays on the menu button after resuming with a controller.
- Landscape catalogue: an empty server now says so instead of « Aucun jeu dans cette sélection », and the list refreshes when the library changes.
- Landscape home no longer shows « moins d'une minute » of play time for a game that was never played.

### Internal

- Split the interface into a portrait package and a landscape console package that never import each other, enforced by a test and described in docs/ui-architecture.md.

## [2026.47.3] - 2026-11-22

### Added

- Manage server-hosted 3DS mods from each game's menu: install textures, RomFS replacements, ExeFS code replacements and IPS/BPS patches, and native Azahar cheat packs with compatibility checks, dependencies and conflict detection.
- Keep installed mods playable offline, choose texture quality per device, repair damaged installations, disable mods, remove unused downloads and return to previous profiles without changing the original ROM.
- Isolate gameplay-mod progress from the original game and bind instant saves to the exact mod profile; synchronize profile choices with revision checks and retain incompatible local checkpoints.

### Fixed

- Dismiss the pairing keyboard before opening the QR camera so it does not compete with the permission prompt.

### Internal

- Define the additive game_mods_v1 server contract and migration requirements; mod catalogue and profile synchronization activate only when the server advertises support.
- Share large texture manifests across the local catalogue, installed packs and profile history to reduce storage and memory use.

## [2026.47.2] - 2026-11-22

### Added

- Play PSP games with bundled PPSSPP, its offline system assets, original touch controls, adjustable rendering resolution and private per-game save synchronization.

### Changed

- Speed up home transitions, raise and tighten the carousel, fade covers beneath the header, and match the web wordmark.
- Fit the pause menu into a compact action grid in landscape and portrait, with a clear resume action and consistent controller navigation.
- Unify popups and dialogs with restrained controls, compact spacing, and fixed titles and actions while longer content scrolls; keep save-version choices compact and side by side when space allows.

### Fixed

- Refresh controller detection and battery status after connection, reconnection and foreground return; show a connected-controller indicator when Android cannot report its battery level.
- Enter each console’s game list immediately and keep repeated upward navigation on the header without opening search until confirmation; outline focused controls clearly.

## [2026.47.1] - 2026-11-21

### Added

- Keep private crash and game-error reports on the device, with explicit approval before sending supported diagnostics, a sharing fallback, and retry after the network returns.

### Changed

- Adapt the landscape XMB scene to the available screen: scale covers and spacing, fade neighbors at the edges, and fit the artwork preview beside readable game text on phones and tablets.
- Bring landscape Home closer to the PSP XMB: label only the active category and game, show previous items above the horizontal axis, and coordinate sliding, scale, fading and soft selection halos.
- Open landscape game actions and tools as side panels with the parent screen still visible; lighten typography, icons and the status bar.
- Use softer background wave sheets and reveal selected-game details and available artwork after a short pause, cancelling stale previews when navigation resumes.
- Make controller navigation respond immediately while the PSP-style home glides into place; accelerate held directions and let longer touch swipes traverse several games.
- Apply downloaded-only filtering and home ordering consistently in portrait and landscape.

### Fixed

- Open the existing save-choice prompt from conflict notifications on launch and when the app is already open, then review pending games without choosing or launching automatically; keep version cards readable in narrow windows.
- Give active XMB labels room to wrap, and return unused preview space to the game title when artwork is unavailable.
- Preserve the opener's controller focus when an inline choice is closed before its initial focus transition finishes.
- Confirm the currently selected game during rapid directional input, including before its visual transition finishes.
- Keep scrollable settings in row order during controller navigation and prevent delayed autofocus from reclaiming the selection.
- Cache home categories and game indexes outside the interface thread, and parse activity dates once per library change.
- Reuse background wave geometry across console changes, give rapid home navigation priority over background motion, and respect reduced motion in background and focus transitions.
- Preserve the last valid checkpoint after a fatal emulator error and offer reporting without restarting the failed game.

### Removed

- Remove obsolete folder and tile screens, ineffective pinning controls, unused font state and the unused Syne font while retaining older stored preferences.

### Internal

- Test home latency and rapid confirmation with normal animations and large local libraries in the optimized emulator pipeline.


## [2026.46.12] - 2026-11-14

### Changed

- Reorganize the README with a project overview, installation and contribution guides, a project image, and support links immediately after the license.

## [2026.46.11] - 2026-11-14

### Changed

- Choose System, Portrait or Landscape for the app interface during setup or in Display settings, and retain the choice across restarts.
- Rebuild landscape console navigation around one permanent home: surface-free console icons scroll horizontally, Catalogue and Favorites lead the carousel, followed by alphabetically ordered consoles; each game list opens beneath the same fixed cross, initially focused on Favorites, and tools open over Home. Game actions live in a cover-anchored menu opened by a touch hold or the controller Options button, without inline favorite or action buttons.

### Removed

- Remove custom folder creation and navigation, and remove the Downloads category and footer shortcuts from landscape Home.

## [2026.46.10] - 2026-11-13

### Added

- Integrate Nintendo 3DS (Azahar) and PlayStation 2 (ARMSX2) cores on Android ARM64, private verified system resources, per-game native save archives and exact core-build checks for save states; physical-device validation remains required.

- Pin games and manual folders to Home, reorder pins from left to right, and create, rename, edit or delete local folders without removing their games. Folders can also be favorites.
- Show the current console’s original controls in the pause menu and highlight their Bluetooth controller equivalents, including remapped buttons, sticks and triggers.
- Hold the controller’s Home/Guide button for three seconds to return to Home; save and close a running game first. A short press opens the menu.
- Add a direct catalogue filter for games installed on the server.

### Changed

- Give every console folder its own recognizable console silhouette, using bundled monochrome vector artwork that remains available offline.

- Use a vertically scrolling library and a separate game page in portrait instead of squeezing the console carousel into a phone layout.
- Put compact scrolling game titles beside their covers in console folders, with a dedicated Light font for metadata aligned at the bottom right, one value per line.
- Build permanent console folders automatically on Home; keep the horizontal folders visible while browsing their games vertically, and accelerate held directional input progressively.
- Group console filters by hardware generation.
- Organize pause options into Image, Audio, System and Advanced categories, with explicit value choices and settings isolated by console and emulator core. Image controls share one page with rotation, touch layout and dual-screen layout.
- Put Catalogue at the far left of Home instead of in the section tabs; open it with Down and a vertical transition.
- Slide the home carousel beneath a stationary enlarged selection at the second slot, with controller, keyboard and swipe navigation.
- Sort recent home games by downloads, local play and server activity so a completed download stays visible before its first play.
- Reduce the search, clock and battery bubbles, restore the avatar’s circular frame, and reserve bold tab-label dimensions to keep the header steady.
- Fill only the favorite heart on Home while retaining the button’s normal surface.

### Fixed

- Recover newer native title/card files after an interrupted session before synchronizing remote progress, retaining the usual conflict choice.

- Calculate pause-menu columns inside the safe area and use the theme text color for headings in both orientations.

- Keep search open after submission, show every matching game and allow scrolling through its results; require explicit activation instead of opening it when focus returns from gameplay.
- Move down to the closest available item in incomplete library, download and catalogue grid rows.
- Protect Home actions and their focus feedback from the camera cutout and the horizontal scroll viewport.
- Extract PlayStation and Dreamcast ZIP discs before launch, retain all tracks, build playlists for multi-disc PlayStation sets, and invalidate extracted content when the ROM changes.
- Use enhanced N64 audio interpolation and a larger audio buffer to reduce harsh sound and underruns.
- Keep emulator startup errors visible with a way back instead of covering them with the loading screen.
- Restore controller focus reliably after settings and gameplay without overriding the player’s next input.

### Internal

- Preserve existing saved progress through the Room v1-to-v2 migration and keep new 3DS/PS2 save metadata private to each account.

- Expand the pending server implementation brief to cover all current native UI, console, content, collection and save requirements, with ownership and acceptance criteria.

- Use ANGLE software rendering and disable unused guest Vulkan in the test emulator to avoid host GPU context crashes; wait for rotation and activity recreation before installing test content, and retain complete suite reports for both build variants.

## [2026.46.9] - 2026-11-12

### Added

- Choose Comfort, Full screen or Compact touch controls with visual previews, a per-console override and an in-game switch; keep custom positions separate for each preset and orientation.

### Changed

- Enlarge the game area with more compact touch clusters, reposition shoulder and system buttons, and keep Menu and Fast forward in a discreet clock-style capsule at the upper-right corner.
- Apply the azure cyan palette in day and night modes, strengthen secondary text contrast and give buttons, search and status controls a shared glossy, finely textured finish with cyan focus lighting.
- Give profile shortcuts soft gradient shading and lit edges, and point the menu toward the profile button.
- Replace the profile list with a compact quick-action grid, account header and synchronization footer, with directional controller navigation and a layout that resizes and rearranges to keep every action visible without scrolling.
- Replace the portrait app name and second navigation row with a dropdown for Home, Favorites, Downloads and Catalogue.
- Make the search and clock/battery bubbles more compact, keep comfortable touch targets, and show the profile picture at the same diameter without an extra background.
- Expand search to the left inside the top bar and show matching games in an aligned dropdown without replacing the current page.
- Use cover grids for downloaded games and put a compact storage card first, with detailed usage available from that card.
- Replace white controller focus outlines with a soft highlight and scale, including on selected home covers.
- Bring the home title and game information closer together and enlarge covers downward while keeping their top spacing.

### Fixed

- Trigger controller actions only once per A press, including favorite toggles and confirmations.
- Keep the chosen home cover selected and focused when returning from settings or opening a game outside the visible row.
- Keep controller shortcuts inside the active menu or dialog, restore focus after inline choices, support A consistently in dropdown menus, limit shoulder navigation to the four tabs, and return through pause submenus before resuming a game.
- Clearly show whether the selected game is a favorite on the home action button.
- Let home covers scroll to the screen edges when full-screen display is enabled, while keeping the header and game actions clear of the camera cutout.

### Internal

- Restart the owned test emulator before optimized-build checks to isolate native rendering state between variants.

## [2026.46.8] - 2026-11-12

### Added

- Browse the full server catalogue from a tab after Downloaded, with search, console, language, source and installation filters, version and file selection, server download progress, and a separate download to the phone.
- Rotate the game image by 0°, 90°, 180° or 270° from the pause menu or game options, remember the choice per game, and keep the DS stylus aligned with the rotated image.
- Group the clock, phone battery and system-reported controller battery in a compact status pill.

### Changed

- Reorganize game options into adaptive columns, keep the game header compact, expose all four rotations directly, and distinguish game removal from other actions.
- Make settings rows and headers more compact, align selected values on wide screens, and remove explanatory text from device and console settings.
- Open a smaller profile menu over the current page, preserve its content and focus, and dismiss it with Back, Start or an outside click without a heading or close button.

- Hide Android system bars throughout the app, with temporary access by swiping from an edge.
- Keep the home screen within the available height, resize covers to fit the game information and actions, and retain horizontal game browsing.
- Maximize the game image using the space needed by the actual touch controls, without an extra top margin, and choose the larger usable layout in landscape.

### Removed

- Stop showing the changelog automatically at startup; keep it available in About settings.
- Remove offline badges and downloaded-game dots from covers; keep undownloaded games gray.

## [2026.46.7] - 2026-11-12

### Added

- Choose a profile picture from the server-hosted avatar catalogue in Account settings, with cached images and an initials fallback offline.

- Confirm before closing the app, with Cancel focused by default for controller navigation.
- Update the visible library instantly through the server event stream, with coalesced conditional reads, automatic reconnection and a ten-second polling fallback for older servers or interrupted streams. Suspend updates in the background, offline and during gameplay.

- Scan one-use pairing QR codes with the Android camera, with manual-code and password alternatives.
- Add short explanations to device and console settings, and a global option to use the camera-cutout area for the game image while protecting controls.
- Require confirmation before manually downloading a game and show download progress directly on its cover.
- Add an explicit play button to the selected game; selecting a cover or touching its artwork no longer starts a game.

### Changed

- Balance the top bar with equally sized search and profile visuals, a smaller status badge, tighter regular spacing and matching touch targets.

- Make the profile status badge smaller and place it at the upper-right corner of the avatar.

- Mark the active section with bold text instead of a rounded background, while retaining the controller focus outline.
- Place the clock to the right of the profile icon in the top bar.
- Order sections as Home, Favorites, Downloads, Search and Profile without wrapping; keep the library inside Home.
- Enlarge home covers, make library covers more compact and gray out games that are not downloaded.
- Present game information and play time below the title, with a single Play or Resume action and save-choice prompts at launch.
- Move library filters to a side button, remove game counts and replace the controller help background with compact icon hints.
- Show connection and synchronization status on the profile avatar; simplify the profile menu and remove the separate settings and sync icons.

- Rebuild welcome and setup screens with centered content, readable opaque surfaces, natural text heights and actions that reflow for longer labels.
- Let settings titles, selected values, recommendation badges, buttons and menus adapt to small screens and larger text.
- Begin a shared French string catalogue for setup and settings explanations, with a documented path to additional languages.

### Fixed

- Link controller focus explicitly from sections to covers to game actions, returning to the same game and keeping horizontal movement inside each row.
- Keep the background continuous behind the top bar and camera cutout, and make profile and settings content scroll into view with a controller.

- Let Android back gestures navigate immediately in the application by reserving immersive mode for gameplay, and restore controller focus when the window becomes ready.
- Avoid blocking the interface on queued emulator operations and coordinate game resets with snapshots.
- Restart Nintendo DS from an initial machine checkpoint, preserving battery saves, instead of dereferencing invalid game metadata in the legacy core reset callback.

### Removed

- Remove selected-game background cover artwork and the redundant resume, play-time and synchronization activity tiles.

### Internal

- Add emulator regression coverage for DS background saves and repeated resets, long labels, large text and right-to-left layouts.

## [2026.46.6] - 2026-11-11

### Changed

- Rebuilt the app website around large, expandable screenshots, a browsable app preview, clearer installation steps and a restrained layout for phones and desktops.
- The website now focuses on seven Western European languages instead of twelve.
- Save and restore games without blocking navigation or reading the previous save into memory.
- Keep library filters, sorting, scroll position and game focus when returning to a screen; prepare sorting and search away from the interface thread.
- Show smoother download progress and automatically resume interrupted downloads when the network returns.
- Reduce the application size with optimized release builds and removal of the unused Material icon collection.

### Fixed

- Identify saves with the ROM actually running on the phone, and refuse incompatible manual save states.
- Release held buttons, turbo and sticks when pausing or disconnecting a controller, independently for each player.
- Finish the final save before closing the emulator, return to the library after a backgrounded game, and record each completed session only once.
- Merge repeated background sync requests while preserving a follow-up for changes made during a sync.
- Move ROMs through a verified temporary file and clear artwork through its cache manager.

### Removed

- Unused game-detail caching, navigation routes, interface helpers and obsolete dependency declarations.

### Internal

- Exercise optimized builds, native cores and the complete server journey in the Android emulator as part of local CI.
- Add regression coverage for large snapshots, save compatibility, input release, download progress and retries, background sync and large catalogue search.

## [2026.46.5] - 2026-11-11

### Changed

- The app is now signed with its own key: uninstall versions up to 2026.46.3 before installing this one.

### Internal

- The release pipeline reads its configuration from Forgejo variables.

## [2026.46.4] - 2026-11-11

### Changed

- The app is now signed with its own key: uninstall versions up to 2026.46.3 before installing this one.

## [2026.46.3] - 2026-11-11

### Internal

- First version published on GitHub with its signed APK, after an interrupted publication.

## [2026.46.2] - 2026-11-11

### Changed

- The presentation website is available in twelve languages.
- The repository documentation is now in English.

## [2026.46.1] - 2026-11-11

### Added

- First version of the RetroHub app: a home screen in the style of a home console, with a row of covers, the selected game's artwork in large, its play time, its latest save and its sync status. Tapping the game launches it; a long press (or the □ button on a controller) opens its menu: new game, favourite, options.
- NES, Super Nintendo, Game Boy, Game Boy Color, Game Boy Advance, Master System, Mega Drive, PlayStation, Nintendo DS, Atari 2600, Nintendo 64 and GameCube games play directly on the phone, even offline; Dreamcast will follow as soon as the server supports it.
- The phone links to the account with a pairing code shown on the web, or with the password.
- A guided first launch sets how you play (touch, controller or both), performance (Balanced by default) and comfort, on a single screen without scrolling.
- Saves and play time sync with the web: a game started on the phone continues in the browser, and the other way round.
- When a save has moved on both on the phone and elsewhere, both versions are shown side by side and nothing is replaced without your choice.
- The in-game menu offers ten save slots, fast-forward, restart and sync on exit; the game is saved automatically.
- Touch controls faithful to each original controller, hidden as soon as a controller is connected.
- The two Nintendo DS screens stack in portrait and sit side by side in landscape, with an optional large main screen or top screen only.
- The interface uses the website's animated blue sky, in light or dark (following the phone by default, adjustable in Appearance).
- Each console has its own settings: emulator, image rendering (sharp, smooth, CRT, LCD, high definition), 3D console resolution, widescreen and fast-forward speed.
- The library is filtered by console and sorted from a single button.
- Settings are organised in four parts: your RetroHub account (shared with the web), this device, consoles and the app.
- From the phone: change your password, see and close browser sessions, remove a device and show a code to link another one.
- The preference for French versions, the autosave interval and each console's emulator are the same as on the web.
- Background sync at an adjustable interval, a notification when a save needs your choice, and a game's save history with restore of an earlier version.
- Per console: pixel-perfect scaling, language, region, aspect ratio, fast boot or with the intro, frame skip, orientation, DualShock controller for PlayStation, turbo and controller buttons of your choice.
- In game: touch controls can be moved and resized by hand, emulator options are set from the menu, and cheat codes can be turned on or off at any time.
- A game's options gather its cheat codes, its save history, updating and removing it from the phone.
- Game rumble, stick dead zone and sensitivity, several players with several controllers, and a menu shortcut of your choice (Select + Start, guide button or L3 + R3).
- A home screen to your taste: game order, hidden consoles, downloaded games only, relaunch of the last game, text size and navigation sounds.
- Downloads continue with the app closed, with their progress in the notifications; games can go on the SD card, favourites can download on their own and forgotten games can make room.
- Parental control: a code protects the settings and the games of your choice.
- Battery saver, sound muted during fast-forward, confirmation before replacing a save, update notice in About, what's new for each version and a shareable log to report a problem.

### Internal

- Each version publishes its signed APK, its SHA-256 sums and the source code on GitHub, with a presentation website.
- Code shared with the future iOS app (Kotlin Multiplatform, Compose Multiplatform).
- Tests of the server contract, sync, controller navigation and a full journey against a real RetroHub server in an Android emulator.
