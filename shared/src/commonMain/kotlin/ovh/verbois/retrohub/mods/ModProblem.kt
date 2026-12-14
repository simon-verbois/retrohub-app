package ovh.verbois.retrohub.mods

import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.mods_problem_account_changed
import ovh.verbois.retrohub.resources.mods_problem_archive_mismatch
import ovh.verbois.retrohub.resources.mods_problem_archive_too_many_files
import ovh.verbois.retrohub.resources.mods_problem_bad_address
import ovh.verbois.retrohub.resources.mods_problem_circular
import ovh.verbois.retrohub.resources.mods_problem_compatibility_unknown
import ovh.verbois.retrohub.resources.mods_problem_conflict
import ovh.verbois.retrohub.resources.mods_problem_disable_first
import ovh.verbois.retrohub.resources.mods_problem_edition_mismatch
import ovh.verbois.retrohub.resources.mods_problem_emulator_unsupported
import ovh.verbois.retrohub.resources.mods_problem_files_missing
import ovh.verbois.retrohub.resources.mods_problem_first_connection
import ovh.verbois.retrohub.resources.mods_problem_foreign_progress
import ovh.verbois.retrohub.resources.mods_problem_game_needed
import ovh.verbois.retrohub.resources.mods_problem_game_uses_mods
import ovh.verbois.retrohub.resources.mods_problem_incomplete
import ovh.verbois.retrohub.resources.mods_problem_invalid_codes
import ovh.verbois.retrohub.resources.mods_problem_invalid_description
import ovh.verbois.retrohub.resources.mods_problem_invalid_files
import ovh.verbois.retrohub.resources.mods_problem_leave_game
import ovh.verbois.retrohub.resources.mods_problem_low_space
import ovh.verbois.retrohub.resources.mods_problem_missing_release
import ovh.verbois.retrohub.resources.mods_problem_needs_network
import ovh.verbois.retrohub.resources.mods_problem_needs_repair
import ovh.verbois.retrohub.resources.mods_problem_network_policy
import ovh.verbois.retrohub.resources.mods_problem_one_version_per_mod
import ovh.verbois.retrohub.resources.mods_problem_other_game_version
import ovh.verbois.retrohub.resources.mods_problem_other_profile_confirmed
import ovh.verbois.retrohub.resources.mods_problem_profile_not_confirmed
import ovh.verbois.retrohub.resources.mods_problem_profile_unreadable
import ovh.verbois.retrohub.resources.mods_problem_progress_not_confirmed
import ovh.verbois.retrohub.resources.mods_problem_recovery_required
import ovh.verbois.retrohub.resources.mods_problem_required_missing_on_server
import ovh.verbois.retrohub.resources.mods_problem_requires_missing
import ovh.verbois.retrohub.resources.mods_problem_same_file
import ovh.verbois.retrohub.resources.mods_problem_same_folder
import ovh.verbois.retrohub.resources.mods_problem_same_program
import ovh.verbois.retrohub.resources.mods_problem_separate_progress
import ovh.verbois.retrohub.resources.mods_problem_too_big
import ovh.verbois.retrohub.resources.mods_problem_type_unsupported
import ovh.verbois.retrohub.resources.mods_problem_unsupported_patch
import ovh.verbois.retrohub.resources.mods_problem_unsupported_textures
import ovh.verbois.retrohub.resources.mods_problem_update_app
import ovh.verbois.retrohub.resources.mods_problem_update_app_for_server
import ovh.verbois.retrohub.resources.mods_problem_version_changed
import ovh.verbois.retrohub.resources.mods_problem_version_clash

/** Why a mod cannot be installed or used; each reason has a translated explanation for the player. */
enum class ModReason(val text: StringResource) {
    LOW_SPACE(Res.string.mods_problem_low_space),
    NEEDS_NETWORK(Res.string.mods_problem_needs_network),
    ARCHIVE_TOO_MANY_FILES(Res.string.mods_problem_archive_too_many_files),
    ARCHIVE_MISMATCH(Res.string.mods_problem_archive_mismatch),
    NEEDS_REPAIR(Res.string.mods_problem_needs_repair),
    ONE_VERSION_PER_MOD(Res.string.mods_problem_one_version_per_mod),
    MISSING_RELEASE(Res.string.mods_problem_missing_release),
    CIRCULAR(Res.string.mods_problem_circular),
    CONFLICT(Res.string.mods_problem_conflict),
    SAME_FILE(Res.string.mods_problem_same_file),
    SAME_FOLDER(Res.string.mods_problem_same_folder),
    SAME_PROGRAM(Res.string.mods_problem_same_program),
    TOO_BIG(Res.string.mods_problem_too_big),
    GAME_NEEDED(Res.string.mods_problem_game_needed),
    EMULATOR_UNSUPPORTED(Res.string.mods_problem_emulator_unsupported),
    EDITION_MISMATCH(Res.string.mods_problem_edition_mismatch),
    UPDATE_APP(Res.string.mods_problem_update_app),
    COMPATIBILITY_UNKNOWN(Res.string.mods_problem_compatibility_unknown),
    TYPE_UNSUPPORTED(Res.string.mods_problem_type_unsupported),
    BAD_ADDRESS(Res.string.mods_problem_bad_address),
    FILES_MISSING(Res.string.mods_problem_files_missing),
    PROFILE_UNREADABLE(Res.string.mods_problem_profile_unreadable),
    ACCOUNT_CHANGED(Res.string.mods_problem_account_changed),
    LEAVE_GAME(Res.string.mods_problem_leave_game),
    UPDATE_APP_FOR_SERVER(Res.string.mods_problem_update_app_for_server),
    VERSION_CHANGED(Res.string.mods_problem_version_changed),
    REQUIRED_MISSING_ON_SERVER(Res.string.mods_problem_required_missing_on_server),
    VERSION_CLASH(Res.string.mods_problem_version_clash),
    NETWORK_POLICY(Res.string.mods_problem_network_policy),
    PROFILE_NOT_CONFIRMED(Res.string.mods_problem_profile_not_confirmed),
    FIRST_CONNECTION(Res.string.mods_problem_first_connection),
    OTHER_PROFILE_CONFIRMED(Res.string.mods_problem_other_profile_confirmed),
    PROGRESS_NOT_CONFIRMED(Res.string.mods_problem_progress_not_confirmed),
    SEPARATE_PROGRESS(Res.string.mods_problem_separate_progress),
    RECOVERY_REQUIRED(Res.string.mods_problem_recovery_required),
    GAME_USES_MODS(Res.string.mods_problem_game_uses_mods),
    FOREIGN_PROGRESS(Res.string.mods_problem_foreign_progress),
    DISABLE_FIRST(Res.string.mods_problem_disable_first),
    OTHER_GAME_VERSION(Res.string.mods_problem_other_game_version),
    INVALID_DESCRIPTION(Res.string.mods_problem_invalid_description),
    INCOMPLETE(Res.string.mods_problem_incomplete),
    INVALID_CODES(Res.string.mods_problem_invalid_codes),
    INVALID_FILES(Res.string.mods_problem_invalid_files),
    UNSUPPORTED_TEXTURES(Res.string.mods_problem_unsupported_textures),
    UNSUPPORTED_PATCH(Res.string.mods_problem_unsupported_patch),
    REQUIRES_MISSING(Res.string.mods_problem_requires_missing),
}

/**
 * A mod operation the player can act on. [reason] selects the translated text and [argument] fills its
 * `%1$s` placeholder when it has one; [message] is only for logs.
 */
class ModProblem(val reason: ModReason, val argument: String? = null) : Exception("Mod problem: $reason" + (argument?.let { " ($it)" } ?: ""))

/** The explanation shown to the player, outside composition (see ModReason.text for composition). */
suspend fun ModProblem.userMessage(): String = if (argument == null) getString(reason.text) else getString(reason.text, argument)
