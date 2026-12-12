# iBOUNCE MUSIX V96 — Online Studio

## What changed
- Existing V95 Home, Music, Videos and Playlists navigation is preserved. Home has two new entry cards: Discover music & videos and Downloads.
- Discover has original maroon-themed hero, server search (song/artist/category), Music/Videos/Kali za Wana filters, direct Play and Download buttons, artwork, empty states and retry.
- Authorized audio streams use the existing circular-disc audio player, animated progress halo, signature wave, gestures, audio focus, equalizer and MediaSession. Video streams use the existing cinematic player. Download sheet is added only for online tracks.
- Format/quality list is supplied by the catalog rather than fabricated. Android DownloadManager handles background transfer, status, cancel and system completion notifications. Files are saved into public Music/iBOUNCE MUSIX or Movies/iBOUNCE MUSIX. The original MediaStore library is refreshed.
- No mandatory pasted song links. The only address entered once is the music catalog server in Discover settings.

## Android Studio
1. Extract the ZIP and open its project folder in Android Studio. Use the project's Gradle wrapper, JDK 17+ and SDK 35.
2. Sync/build the project and run on a device. The original applicationId and Firebase configuration remain unchanged; versionCode is 62.
3. Grant media and (if prompted) notification permissions. Legacy Android 8/9 also requests storage permission when downloading.
4. Home > Discover music & videos > Connect server. Enter the actual deployed HTTPS origin (no path).
5. Search "Maroon Pulse", stream the test song/video, choose a download format, and check Downloads and the original offline library.

## Backend (Render)
The backend directory includes a FastAPI API, Dockerfile, sample catalog and real original test files. It has not been deployed.
- Push the project to your own private repository. In Render create a Docker Web Service, root directory `backend`, Dockerfile `Dockerfile`, health check path `/health`. Alternatively use the supplied render.yaml blueprint.
- After deployment open your actual service URL plus `/health`; it should return status ok and 2 demo catalog entries. Enter the service origin in Android Discover settings.
- Catalog: GET /v1/catalog?q=maroon&filter=audio. Media: GET /media/{filename}; supports Range requests for seeking.
- Local test: cd backend, install requirements, then `python -m uvicorn main:app --host 127.0.0.1 --port 8001`. Local HTTP is for backend testing only; the Android app requires HTTPS.

## Load authorized full-length music
The included files are 16-second original demo recordings and video visualizations, not mainstream tracks.
Add recordings you own or have permission to stream, download and convert, including permission for any artwork. With FFmpeg and ffprobe installed:
```
python backend/add_release.py "path/to/audio.wav" --id my-release --title "My Song" --artist "My Artist" --category "Kali za Wana" --license "Artist agreement" --confirm-rights
```
Add `--cover path/to/cover.png` if appropriate. Video input produces available MP4 resolution variants at or below source height plus audio variants when available. Bitrates describe output encoding, not improvement in source fidelity. The importer updates catalog.json and creates actual files. Redeploy for catalog updates. Do not use Render ephemeral storage for permanent user uploads. For a production catalog use durable object storage/CDN, metadata database, rights agreements and service rate limits.

This version does not extract YouTube audio, bypass any source's download restrictions, provide a commercial catalog or claim to implement SnapTube's proprietary engine. It gives the direct-search/play/download workflow using rights-cleared sources.

## Verification / limitations
- Backend tests cover health, search, filters, real downloads, unknown files, and HTTP range streaming.
- All 11 Java source files were syntax-parsed by the JDK compiler. Android SDK/Gradle dependencies are not installed in the build environment, so no APK build or device test was performed.
- Actual Android streaming, MediaStore indexing, notification and downloaded-file round trips need device acceptance testing after Render deployment.
- Existing V95 service keeps MediaPlayer in the Activity; process-independent playback is unchanged and remains a future reliability improvement.
