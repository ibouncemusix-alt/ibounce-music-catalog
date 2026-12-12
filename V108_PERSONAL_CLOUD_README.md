# V108 — Personal Cloud Backup

This version keeps V107 Google Authentication, Artist Studio, Discover, original player design/wave animation, and the existing Render backend. No new backend deployment or Firebase billing plan is needed. Keep the updated google-services.json you downloaded after registering your SHA fingerprints; replace the bundled older copy with it before building.

## How the user backs up their own music
1. Settings → Cloud Backup Studio → Back up my songs.
2. Select the audio files they are authorized to store.
3. Android's Save As document picker opens with a suggested iBOUNCE-Music-YYYYMMDD-HHMM.zip filename. Choose Google Drive, another compatible signed-in cloud document provider, or a local destination.
4. Keep Studio open until the archive is written. Confirm cloud sync in the chosen provider. A file saved to local storage is not a cloud backup.
5. On another device, choose Restore my songs and select the archive from the same cloud account. The music is copied to the device library (Music/iBOUNCE Restored on Android 10+); rescan the library if necessary.

Cloud document providers and their ability to create/read documents vary by device and provider. Google Drive may not appear on every device. If unavailable, save to local storage and upload the archive yourself with your preferred cloud provider's official app; retrieve it to restore. The old individual-file folder copy/restore remains available where the provider supports folder access.

## Architecture and limits
- Uses Android Storage Access Framework ACTION_CREATE_DOCUMENT and ACTION_OPEN_DOCUMENT, not direct Google Drive API, private Drive OAuth tokens, or iBOUNCE storage. Google Drive API can remain enabled but is not used for this backup.
- No third-party file access or transfer to Render/Firebase; only the selected audio files are written to the explicitly selected destination. Archive is a normal ZIP, not password encrypted. The cloud provider's account and sharing controls protect it; avoid public/shared destinations for private files.
- Streaming format preserves original file bytes; does not transcode. Limit 1,000 tracks, 1 GiB per song, 10 GiB total per archive. Supported audio extensions include MP3, M4A, AAC, FLAC, WAV, OGG, OPUS and common others.
- Restore validates the archive format, bounded marker, per-entry size, CRC while reading, safe filenames and completion marker. No archive path is extracted to the file system. MediaStore inserts new files rather than overwriting originals. Failed restores keep already restored successful tracks and report interruption; incomplete backups may remain at the selected destination. No automatic background sync or guarantee of cloud-provider sync. Older Android versions require storage permission to restore to shared music.
- Direct API-driven backup requires reviewing Google Drive API policies and any necessary written permission https://developers.google.com/workspace/drive/api/terms. This update does not claim direct API integration.
- Android source syntax and XML are checked locally. Full Android Studio build, Google authentication and real provider uploads/restores must be tested on a device. Do not delete any originals until an archive has been successfully restored and verified.

Archive engine JVM smoke test with mocked Android document storage: two files backed up and restored byte-for-byte; traversal filename rejected; incomplete archive reported; original files retained. This does not validate the actual Android cloud provider or device permissions.
