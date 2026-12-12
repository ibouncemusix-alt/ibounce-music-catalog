iBOUNCE MUSIX V44 — RINGTONE STUDIO

Changes:
- Music song three-dot menu now offers both full-song ringtone and Ringtone Studio (trim).
- Ringtone Studio has adjustable start/end sliders, selection duration, and clip preview.
- Save clip exports selected portion to Ringtones/iBOUNCE MUSIX using Android MediaStore.
- Set as ringtone asks for Android Modify system settings permission when necessary.
- Original song remains unchanged; processing is entirely offline.

LIMITATIONS:
- Supports MP3 (frame-aligned copy) and AAC/M4A (MP4 container remux) sources.
- WAV, FLAC, OGG and other formats are not yet supported for clipping.
- MP3 bit-reservoir encoding may cause a brief glitch at a trimmed start.
- Maximum UI seek range is 10 hours, limited by integer seconds; shorter songs use their actual duration.
- Android devices may differ in ringtone format compatibility.
- Preview uses a temporary independent MediaPlayer; it does not alter the main player.
- App has not been compiled/tested on Android in this environment; run Gradle build and device tests.

TEST:
1. Build in Android Studio.
2. Open Music > song three-dot menu > Ringtone Studio (trim).
3. Adjust start and end; Preview.
4. Save clip, or Set as ringtone and grant Modify system settings.
5. Check Settings > Sound > Phone ringtone.
