# V56 — Google Drive Music Backup (user-selected)

Settings → Google Drive Music Backup → select local audio files → choose a folder under Google Drive in Android's document picker. The phone must have Google Drive installed, signed in, and available as a document provider. The user chooses the destination and authorizes it; the app never receives Google credentials.

Settings → Restore Songs from Drive → select the backup folder. Audio files directly inside that folder are copied into Music/iBOUNCE Restored using MediaStore. Restoring twice creates duplicates; folders inside the chosen folder are not recursively scanned. This is a manual file backup, not automatic sync or playlist backup. Android's Drive document provider can be unavailable on some phones, and transfers may depend on network connectivity. Files must be ones the user is permitted to copy.

All file copies run off the UI thread. Backup completion counts indicate the document provider accepted copies; confirm upload completion in Google Drive before deleting local originals. No Google Cloud project, OAuth client secret, or app-owned storage server is required for this Storage Access Framework approach.

Build and test in Android Studio on a real device. The environment used to prepare this ZIP does not have the Android SDK/Gradle toolchain for a full build.
