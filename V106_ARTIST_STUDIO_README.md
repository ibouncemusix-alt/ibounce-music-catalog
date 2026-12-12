# iBOUNCE MUSIX V106 — Artist Studio

## What's new
Home → Artist Studio. The existing V105 audio/video player, signature wave animation, Discover experience and existing music features are unchanged. Studio is a separate native Android Activity with a dark/pink design, Google channel authorization, 7/30/90-day reports, views, watch hours, average view duration, likes, comments, shares, subscriber gains/losses, daily views, countries and top videos. It uses real Google reports, not sample values. Only the consenting channel's aggregate analytics are available; no arbitrary third-party channel IDs or audience identities.

## 1. Update your existing backend repository
Use the separate V1.4 backend patch ZIP. Copy its main.py, artist_analytics.py and Dockerfile into your current deployed backend folder (repository root if that is where your existing main.py lives). Keep existing youtube_provider.py, audius_provider.py, commons_provider.py, requirements.txt, catalog.json, media, and existing settings. Do not replace your own catalog with a sample. Deploy as Docker using one Uvicorn worker. If you use a custom Render start command, use the same port and --no-access-log. Leave your existing YOUTUBE_API_KEY in place.

## 2. Configure Google Cloud
1. In the same Google Cloud project, enable YouTube Analytics API and keep YouTube Data API v3 enabled.
2. Configure Google Auth Platform branding and audience. For development, use Testing and add the Google account(s) permitted to test. Add your app's privacy policy and required branding details.
3. Under Data Access, request these read-only scopes:
   - https://www.googleapis.com/auth/youtube.readonly
   - https://www.googleapis.com/auth/yt-analytics.readonly
4. Create an OAuth 2.0 Client ID of type **Web application** (the backend handles the code exchange).
5. Set the authorized redirect URI to your actual HTTPS Render backend service origin plus /v1/artist/oauth/callback (for example, https://your-service.onrender.com/v1/artist/oauth/callback). It must match exactly. Do not use the GitHub Pages or magazine domain unless that server actually handles the backend callback.
6. Save the client ID and secret privately. Never commit the secret to GitHub or put it in Android code.

## 3. Render environment variables
In the existing backend's Environment settings, set:
- YOUTUBE_ANALYTICS_CLIENT_ID = the new Web OAuth client ID
- YOUTUBE_ANALYTICS_CLIENT_SECRET = the new Web OAuth client secret
- YOUTUBE_ANALYTICS_REDIRECT_URI = the exact authorized redirect URI from step 5

Keep the existing API key and other settings. Redeploy. Open https://YOUR-BACKEND/v1/artist/status; configured:true means the variables are present and syntactically valid, not that Google access has been tested. Check /health again to confirm the old catalog still works.

## 4. Android Studio
Open the V106 project, sync Gradle, build/install the app. Existing app ID is unchanged. Reuse the same signing key to update an existing installed release. V107 automatically uses the configured music service; no user-entered server address is needed. Go Home → Artist Studio → Connect channel. Google consent opens in the external browser; select an account with a channel you manage, grant both read-only permissions, then return to the app. Choose 7/30/90 days and refresh. Disconnect closes the app session and attempts to revoke the Google access token. If revocation is unavailable, you can remove the app from Google Account third-party connections.

## Important limitations and launch checklist
- OAuth is separate from the public Data API key. The user must authorize their channel.
- No monetary analytics (revenue) is requested; that requires separate permission. No uploads/deletions or individual viewer data.
- Google reporting delays, suppressed metrics and report availability vary; unavailable values are shown as unavailable or a dash, not fabricated zeros. Watch hours are converted from estimated watch minutes.
- This is a test-release session architecture: one backend instance, in-memory session state, no refresh token, access valid up to 45 minutes. Restart/sleep/redeploy clears sessions; after exiting Studio, reconnect. Expired sessions cannot be reused and are cleaned on subsequent requests. Do not expose OAuth callback query parameters in proxy logs. Before broader public use, complete any Google OAuth verification, privacy disclosures and API policy requirements, and add production-grade rate limiting/monitoring and protected shared state if scaling beyond one instance.
- The backend automated test suite uses mocked Google results and passes. Live OAuth with your credentials and Android build/device testing are required; no live Google account or Android SDK build was available here.

Official docs:
https://developers.google.com/youtube/analytics/reference/reports/query
https://developers.google.com/youtube/analytics/channel_reports
https://developers.google.com/identity/protocols/oauth2/web-server
https://developers.google.com/youtube/terms/developer-policies
