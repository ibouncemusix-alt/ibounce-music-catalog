# iBOUNCE MUSIX V98 — Discover Studio
Android-only upgrade from V97. The working Render V1.3 backend and Google Cloud API key stay exactly as they are; no new repository or backend deployment is required.

## New Discover screen
- Open Home → Discover music & videos. The default Discover music tab immediately requests real YouTube music videos. No separate "Explore YouTube" entry or link-paste step.
- Swipe the first three featured results horizontally. Each banner displays the provider thumbnail, title, channel, attribution, and a direct Play now button.
- Additional videos appear in a two-column grid. Search by artist or title; Featured, Latest, Bongo Flava, Afrobeats, Amapiano and Kali za Wana let users browse without typing. Latest uses the API's latest ordering, and Kali za Wana is a discovery category, not a ranked chart.
- Select any card to open the existing official embedded player inside the app. Local audio pauses first and is not resumed automatically. Return using Back to the same Discover feed. The duplicate external navigation button is hidden during normal playback; YouTube's official player controls and links are retained, with a fallback for network errors.
- Downloadable is a separate tab for existing authorized audio and video catalog, format choices and download workflow. No YouTube extraction or downloading is added.
- The existing local audio/video UI, signature waveform, cover gestures, equalizer, library and navigation remain unchanged visually.
- Retained server address via the same shared-preference key; no YouTube API key in Android code. Short-lived result/cache reuse, bounded image memory, deduplication and explicit connection/loading/error states.

## Install
1. Extract this ZIP into a new local folder.
2. Open the extracted Android project in Android Studio and sync Gradle.
3. Build and install using the same signing key as the installed V97. Version code 64, version name 98.0-discover-studio, same application ID.
4. Open Discover and check the featured cards, thumbnail grid, Latest, search (e.g., Diamond Platnumz), playback/back, and Downloadable tab.
5. If backend address is missing, tap the settings gear to connect your currently deployed HTTPS Render URL (origin only).

## Verification
13 Java source files pass Java 17 syntax parsing. Manifest parses and all 28 unchanged backend tests pass (mocked providers, local media fixtures). The Android SDK is not installed in this environment, so full Android build and on-device UI/playback checks must be performed in Android Studio and on your phone. No live API key or account is needed to build the project; the existing Render backend remains responsible for data access and quota.

Previous version README files document older navigation and are included as history only.
