package ovh.verbois.retrohub.platform

import androidx.core.content.FileProvider
import ovh.verbois.retrohub.R

/**
 * Shares the downloaded update APK with the system installer. A class of its own, declared only in
 * src/githubUpdates/AndroidManifest.xml, so it never merges with the report provider and no other
 * build contains it.
 */
class UpdateFileProvider : FileProvider(R.xml.update_file_paths)
