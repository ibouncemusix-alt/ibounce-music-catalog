# iBOUNCE MUSIX V101 — Hero redesign
A strictly visual redesign of the Discover featured banner, based on V100.

- Artwork-led 16:9 composition on regular phone widths; height is capped for large/landscape layouts. Actual YouTube thumbnails retain their aspect ratio and are not covered by text.
- Artwork has soft 18dp corners, without the former bulky maroon gradient panel.
- Song title and artist metadata sit directly on the deep-dark page; discreet pink source attribution is aligned on the right.
- Centered small pagination marks and compact pause/resume icon with 48dp touch targets.
- Existing six-second auto-slide, slide/fade transition, manual swipe and one-tap playback are preserved. No Watch Video or Play Now button on the cards.
- Search, discovery grid, downloads, original audio/video UI and all backend files are unchanged.

Install using Android Studio, same signing key and existing API configuration. Version code 67. No Render or GitHub replacement needed.
13 Java files passed syntax parsing; manifest validation and ZIP integrity checks passed. Full APK/device testing remains pending, including actual artwork, narrow screens, font scaling, and carousel gesture behavior.
