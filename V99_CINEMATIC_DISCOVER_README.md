# iBOUNCE MUSIX V99 — Cinematic Discover
A targeted upgrade to the YouTube-powered featured banner carousel in V98.

- Real YouTube artwork, titles and channels from the already configured V1.3 backend.
- Full-width featured cards with a deep maroon/black gradient information area, pink play action and clean typography. YouTube thumbnails remain intact.
- Automatic advancement every 6 seconds through up to three featured music results, looping to the first.
- Smooth 420 ms horizontal slide and crossfade. Swipe left/right or select an indicator to move manually. Each manual interaction resets the countdown.
- Pause/resume auto-slide control. Auto-slide starts paused for users with reduced animation or touch-exploration settings; transitions respect the system animator setting.
- Rotation only advances when the banner is sufficiently visible and the window has focus. Leaving Discover cancels the timer. Playing a video or switching apps suspends rotation.
- Rotating previews are images, not automatically playing videos. Play now opens the official embedded YouTube player.
- Search, categories, two-column grid, authorized downloads and the original offline player remain unchanged.

## Install
Extract and open in Android Studio. Build/install using the same signing key as V98. Version code 65 / version name 99.0-cinematic-discover. Same application ID and existing server settings.
No GitHub or Render redeployment and no new Google API key are required.

## Verify on phone
Open Discover, wait six seconds, swipe in both directions, tap an indicator and pause/resume.
Scroll down and ensure the carousel does not rotate off-screen. Open a video, return, and confirm rotation resumes. Check search, other categories and downloads. Turn off system animations and confirm slides change without animation.
Only Java syntax checks and manifest/ZIP verification were possible here; full Android compilation and physical-device animation testing remain pending.
