# iBOUNCE MUSIX backend V1.3 — YouTube Data API v3

This update preserves the V1.2 local / Audius / Commons download catalog. YouTube search is a separate metadata-only endpoint. YouTube results do not expose download buttons or direct media URLs.

## Deploy on existing Render service
Extract the backend patch and upload `main.py`, `youtube_provider.py`, `audius_provider.py`, `commons_provider.py` and `Dockerfile` to the root of your existing ibounce-music-catalog GitHub repository. Replace existing files with these names. Keep `requirements.txt`, `catalog.json` and `media/` intact. Test modules are optional. Commit and deploy.

1. Google Cloud Console: select your project, open APIs & Services > Library and enable YouTube Data API v3.
2. APIs & Services > Credentials: create an API key, restrict it to YouTube Data API v3. Apply any feasible server restriction for your Render hosting configuration. Never put this key in the APK, frontend or repository.
3. Render > your existing service > Environment: set YOUTUBE_API_KEY to your actual key. Optional YOUTUBE_REGION=TZ defaults to Tanzania; change to another two-letter country code if needed. Save/redeploy.
4. Preserve existing AUDIUS_ENABLED and COMMONS_ENABLED values, if configured. Those integrations are for separately permitted media.
5. Open the actual Render HTTPS origin + /v1/youtube/status. Expected: {"configured":true,"source":"YouTube"} (checks configuration only).
6. Open /v1/youtube/search?q=diamond&order=latest. A successful response contains YouTube titles, channels, thumbnails, video IDs and dates. The search API filters for music category, strict SafeSearch, embeddable and syndicated videos, but availability can still vary. Searches consume API quota; small TTL caching is included.

## Android
Install V97 with the same application ID. The existing Render address is retained when upgrading the app with the same signing identity.
Open Home > Discover music & videos > Explore YouTube music videos. Enter a song or artist, use Relevant or Latest uploads, then Watch video. The dedicated player uses the official YouTube embed, with the app identity as Referer. YouTube controls, ads and restrictions are not modified. Embedded video pauses/stops when leaving the activity. If a video cannot be embedded, use Open in YouTube.
The offline player, signature waveform, local library, original video player and authorized Download Studio are unchanged visually. The app pauses current audio when entering YouTube Discovery so playback cannot overlap. No YouTube downloads, MP3 extraction, or background playback.

## Tests and limits
28 backend tests pass with mocked external providers and real local FFmpeg fixtures. Thirteen Java source files pass compiler syntax parsing and the AndroidManifest XML is valid. Android SDK and full Gradle dependencies are unavailable in the workspace, so APK compilation and physical-device testing remain pending. Google API connection requires your actual server key; no live credential was provided. Test the deployed service and playback on a phone. Keep the APK signed with the same key for an in-place update. Do not enable monetization or other uses that conflict with provider terms. 
Official references: 
https://developers.google.com/youtube/data/reference/rest/v3/search/list
https://developers.google.com/youtube/terms/required-minimum-functionality
https://developers.google.com/youtube/iframe_api_reference
