# Premium Tube

A personal, learning-only Android video client built with Kotlin + Jetpack Compose.
Not affiliated with or endorsed by YouTube or Google.

## Download
Latest APK: **[Releases](https://github.com/dewgames95-ship-it/Youtubealternative/releases/latest)**.
The app also checks for updates itself and installs new versions in-app.

> If install is blocked with "verification failure", turn off *Play Protect → Scan apps* while updating,
> or use "Install anyway".

## Features
- Home, Subscriptions (tap a channel avatar to filter), Shorts, You, History, Watch later, playlists
- Sign in with your Google account: like / dislike, subscribe + bell options, save to Watch later / playlists
- Player: 720p start with auto quality up to 1080p (higher on manual pick), speed sheet, captions (English first,
  auto-translate), chapters, storyboard seek preview, ±10s with haptics, fullscreen with "More videos"
- Background playback with media notification, new-upload notifications
- Comments: threads, replies, like / dislike, post and reply
- Shorts: swipe pager, 2x hold on edges, seek bar, description, captions, quality, Ask
- Channel page: Home, Videos, Shorts, Live, Playlists, Posts, About
- Downloads (no watermark) saved to Movies/Premium Tube
- Ask about a video (Gemini) with auto model switching, plus "Ask Gemini" app hand-off
- Live view count refresh, feed cache for instant start

## Build
```
./gradlew assembleRelease
```
CI (`.github/workflows/release.yml`) builds every push to `main` and publishes a release `v1.0.<run+100>`.

## Note
For personal experiments and learning only.
