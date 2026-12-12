# iBOUNCE MUSIX V107 — One Account, Automatic Music Service

## Experience
- After the original splash, new users see a branded welcome screen: Sign in with Google or Continue as guest.
- Firebase Authentication stores the signed-in session using the SDK. No Google password is ever requested by iBOUNCE. Returning signed-in users go directly Home.
- My Account in Home and Settings shows the signed-in name and email, sign-out and an explicit, confirmed Firebase account-deletion action. Guest mode keeps local playback, the existing on-device library and public music discovery available. Artist Studio requires app sign-in first.
- The original audio/video player, wave animation, playlists and Discover hero remain intact.
- Discover, direct permitted downloads and Artist Studio use the HTTPS service origin defined once in ServiceConfig.java:
  https://ibounce-music-catalog.onrender.com
  This is the same service previously tested by the owner. End users never see a server address field or configuration button. Old download history is kept; the old manual server preference is ignored. Use friendly retry messages if the network is unavailable.

## Owner setup: one time
1. Go to Firebase Console → project ibounce-musix → Authentication → Sign-in method → Google → Enable → select support email → Save.
2. In Android Studio terminal on Windows run: gradlew.bat signingReport
   Register SHA-1 (and preferably SHA-256) for the app signing certificate(s) you actually use in Firebase Project settings → Your apps → Android app com.ibouncemusix.ibmplayer. For Play-distributed builds also register the Play App Signing certificate. Test the matching debug or release build.
3. Download the refreshed google-services.json from that same Android app in Firebase and replace app/google-services.json. The file must contain the correct web OAuth client, matching package and project. Do not put an OAuth client secret or private signing key in Android.
4. Open V107 in Android Studio, Gradle sync, build and install. Launch and sign in with a test Google account. The project uses Firebase Auth and Android Credential Manager. No need for a new Firebase project.
5. Test: first launch, guest, Google sign-in, app restart, sign-out, sign-in with another account, account deletion (test account only), Discover playback, permitted catalog download, and Artist Studio.

## Backend
V107 uses the existing V1.4 Artist Studio backend (see V106_ARTIST_STUDIO_README.md and backend/ARTIST_STUDIO_SETUP.md). No new backend upload is necessary if V1.4 is already deployed. If it is not, deploy V1.4 and configure its separate analytics OAuth credentials. No server address input is required in V107; the earlier README's manual Discover settings step is obsolete. The owner can update ServiceConfig.java and rebuild if the service address changes. Firebase sign-in credentials are not sent to Render: current public catalog endpoints remain public, and Artist Studio's protected data requires a separate Google OAuth consent for the selected channel, using the existing server-managed read-only authorization. Do not treat the app-side sign-in gate as server-side identity verification; future private account services must verify Firebase ID tokens server-side and enforce per-user access. Cloud Backup continues to use the device's authorized Google Drive file picker; sign-in does not automatically grant Drive access or sync the local library. Sign-out/deletion do not delete local media or Drive files and do not revoke previously granted channel OAuth consent; use Artist Studio Disconnect or Google Account third-party settings for that.

## Test status and release
The source and XML have been checked; the backend test suite has no changes. Full Gradle compilation and real Firebase sign-in/device testing require your Android Studio signing configuration and internet access. The deployed server address is based on the earlier successful setup; live health verification was not available here. Before public release, provide a privacy policy accurate to actual Google/Firebase usage and a public account deletion request route for Play requirements, verify OAuth consent and the Firebase settings, and test both sign-in and deletion. This release creates an identity foundation; it does not yet implement synchronized favorites, playlists or cloud profiles.

Official configuration reference:
https://firebase.google.com/docs/auth/android/google-signin
