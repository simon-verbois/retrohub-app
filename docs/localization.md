# Localization and adaptive text

The interface is localized in seven languages: English (`en`, the source and the default), French
(`fr`), German (`de`), Spanish (`es`), Italian (`it`), Dutch (`nl`) and Portuguese (`pt`). Everything
that is not interface text is in English: code comments, KDoc, logs and diagnostics, identifiers, test
names, scripts, documentation, README and CHANGELOG.

The game's language preference (store region, emulator menu language) is a separate device setting; it
is never the interface language.

## Where the strings live

| Module | Files | Used with |
| --- | --- | --- |
| `shared` | `shared/src/commonMain/composeResources/values[-xx]/strings*.xml` | `stringResource(Res.string.key)` in composition, `getString(Res.string.key)` in suspend code |
| `app` (Android only) | `app/src/main/res/values[-xx]/strings.xml` and `qr_strings.xml` | `context.getString(R.string.key)` |

`values/` is English. Each other language has a `values-<code>/` folder with the same file names.
Compose resources generate `Res.string.*` and `Res.plurals.*` (package `ovh.verbois.retrohub.resources`).

One file per area, and key prefixes that name the area:

| File | Prefix | Area |
| --- | --- | --- |
| `strings.xml` | `welcome_`, `setup_`, `setting_`, `action_`, `console_`, `download_`, `performance_` | welcome, setup wizard, settings, shared actions, console interface |
| `strings_api.xml` | `api_` | errors of the server client |
| `strings_sync.xml` | `sync_` | downloads and save synchronization |
| `strings_account.xml` | `account_` | pairing and account |
| `strings_diagnostics.xml` | `diagnostics_` | problem reports |
| `strings_app.xml` | `app_` | app-wide messages (`AppContainer`) |
| `strings_onboarding.xml` | `onboarding_` | first launch |
| `strings_catalogue.xml` | `catalogue_` | catalogue screens |
| `strings_launch.xml` | `launch_`, `session_` | game launch checks and in-game messages |
| `strings_play.xml` | `play_` | game screen, pause menu, game options |

Add new keys to the file of their area; create a `strings_<area>.xml` (in all seven languages) for a new
area. The Android module uses the `app_` prefix (`app_channel_*`, `app_download_*`, `app_game_*`,
`app_engine_*`, `app_report_*`) plus the QR scanner strings.

## Writing strings

- Translate complete messages. Never concatenate translated fragments and never build a plural with
  `if (n == 1)`: use a `<plurals>` resource and `pluralStringResource` for counts.
- Use positional placeholders, `%1$s` for text and `%1$d` for numbers, so a language can reorder
  them. A translation must keep the same placeholders as English. A literal percent sign after a
  placeholder is written `%` (`%1$d %`).
- Escape `'` and `"` with a backslash, and a leading `@` or `?`. Write `&amp;` and `&lt;`.
- Do not insert manual line breaks to fit a phone, and do not translate serialized enum names, core
  identifiers, console, game or brand names, or server API values.
- Style: natural, informal "you" (`tu`, `du`, `tú`, `jij`, `você`); short and direct, no jargon.
  Portuguese is neutral Brazilian-style imperative. No explanatory sentence under a setting.
- Prefer typed data over text outside composition. When code that is not composable must produce
  text (an API error, a launch check, an in-game notice), build it in a suspend function with
  `getString`, or pass an already resolved string. `ApiException.message` is resolved at the throw
  site this way; the constructors have English defaults, which the JVM tests rely on.
- An exception: the libretro core option labels (`ui/play/CoreOptionText.kt`) are keyed by strings that
  come from the cores at run time, so they live in the `CoreOptionTranslations` table
  (`key | en | fr | de | es | it | nl | pt`) with English as the fallback.

## Interface language

Settings > Language and region starts with the interface language: "System default", or one of the
seven languages, each written in its own name (`InterfaceLanguage`). The choice goes through
`Platform.interfaceLanguage` / `Platform.setInterfaceLanguage`.

- Android 13 and later use the platform per-app locale (`LocaleManager.applicationLocales`). The
  system stores it, recreates the activities and lists the languages in its own settings from
  `res/xml/locales_config.xml`.
- Android 8 to 12 store the choice in `InterfaceLocale` (SharedPreferences), apply it as the process
  default and to each activity context, then recreate the activity.
- Keep `locales_config.xml` and `InterfaceLanguage` in step. The game language is a separate setting
  and must never be reused as the interface language.

## Adding a language

1. Create `values-<code>/` in `shared/src/commonMain/composeResources/` and in `app/src/main/res/` with
   a translation of every file of `values/` (the same keys and placeholders).
2. Add the code to `SUPPORTED_UI_LANGUAGES` (`shared/.../api/UiLanguage.kt`) and to
   `app/src/main/res/xml/locales_config.xml`.
3. Add the code to `languages` in `shared/src/jvmTest/.../i18n/TranslationsTest.kt`.
4. Check the long strings in the layouts below, then update this page and the CHANGELOG.

`TranslationsTest` and `StringResourcesParityTest` fail when a language lacks a key or a file, or when a placeholder differs from the
English source. `lintDebug` reports missing translations in the Android module.

- User-visible enum labels are `StringResource`s resolved in composition. Code outside composition
  passes typed data (for example `ModProblem` with a `ModReason`) and the screen resolves the text.
- Dates, relative times, durations and sizes (`core/Time.kt`) are not resources: they are formatted
  without a composition, so they read an in-code table for the seven languages and take the language
  code as the last parameter (the device language by default).

## Language selection

- Android 13 and later: `locales_config.xml` (declared by `android:localeConfig` in the manifest) lists
  the seven languages, so the system settings offer a language for the app alone. Before Android 13 the
  phone's language applies. The app keeps the default (English) for any other language.
- Compose resources pick the platform locale on Android and iOS and fall back to `values/`.
- `uiLanguageCode()` (`api/UiLanguage.kt`) returns the current interface language, limited to the
  seven. `RetroHubApi` sends it as `Accept-Language` on every request, so the server localizes its
  messages (errors, maintenance, conflicts) in the same language. `ApiContractTest` covers it.

## Tests

- JVM tests run with an English locale (`user.language=en`) set in `shared/build.gradle.kts`, so
  assertions on app text are deterministic. Tests that need another language pass it explicitly (for
  example `TestApi.language`, or the `language` parameter of the core option functions).
- The instrumented and end-to-end tests assert French text: `scripts/test.sh` sets the app language to
  French (`adb shell cmd locale set-app-locales`) before they run.
- The screenshots on the website are taken in French for the same reason.

## Layout rules

German and Dutch strings are the longest, often 30 to 50 % longer than English.

- Let interface labels, selected settings values and descriptions wrap at the user's text size.
  Use minimum heights, never a fixed height for translated text. Do not shrink text to conceal
  an overflow or override Android's font scaling.
- Put a setting's selected value below its title, with its short explanation underneath. Keep only
  compact controls such as switches and disclosure arrows at the trailing edge.
- Keep recommendation badges separate from option labels. All options remain available through
  scrolling on a short display.
- Action groups measure their actual labels with the current font scale. When they cannot fit
  side by side, stack them and let the primary button grow vertically.
- Setup has a scrollable body and a separate action area. Settings and dialogs scroll naturally.
  Keep system insets around navigation and controls, even when the game image uses the camera area.
- Ellipsis is reserved for compact library summaries where opening or selecting the game reveals
  its full title. It must not hide an action, preference or selected value.
- Text in pixel-font chips and tabs must still fit the longest language: shorten the English key
  rather than truncating.

## Verification

`AdaptiveLayoutTest` checks a 320 dp portrait viewport, 200% text, a long account name, expanded
German-like messages, right-to-left layout, and both sky themes. It inspects Compose text layout
results for actual clipping, and saves screenshots under the application's `test-screens` directory.
The complete end-to-end journey also verifies portrait and landscape screens and Android's back
gesture. Review screenshots as well as test results; a message fitting in its layout is necessary
but not sufficient for a readable interface. Check German and Dutch on a new screen before release.
