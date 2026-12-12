# iBOUNCE MUSIX V34 — Firebase new-music alerts

The existing V33 playlist and player code is retained. Firebase config is at `app/google-services.json`.

## Build
Open this folder in Android Studio, allow Gradle to sync, then run on your phone with internet. Grant notification permission on Android 13+. Device subscribes to FCM topic `new_music` on app launch.

## Test
Firebase Console > Messaging > Create campaign > Notifications; choose your Android app and send a test message using an FCM registration token, or target the `new_music` topic when available. A backend can send FCM **data** messages with keys `title` and `artist` to topic `new_music` using the Firebase Admin SDK. Do not place service-account credentials or FCM server credentials in the app or website frontend.

## Important limitations
A server-side publisher/trigger is **not included**: uploading this Android app does not automatically detect new Blogger/Spotify songs. Build a trusted server process to detect genuinely newly published tracks, deduplicate, and send messages using Firebase Admin SDK. The notification opens the app home screen, not a specific track. On Android, permission or system restrictions may suppress notifications. This code has not been compiled in this environment.
