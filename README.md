# WaveWall

<p align="center">
  <img src="screenshots/icon.png" width="200" alt="WaveWall icon">
</p>

Android app that turns your home and lock screen wallpaper into artwork for the song you're listening to. When music plays, WaveWall builds a wallpaper from the album art. When it stops, your original wallpaper comes back.

## Screenshots

<p align="center">
  <img src="screenshots/ss1.png" width="180" alt="Screenshot 1">
  <img src="screenshots/ss2.png" width="180" alt="Screenshot 2">
  <img src="screenshots/ss3.png" width="180" alt="Screenshot 3">
  <img src="screenshots/ss4.png" width="180" alt="Screenshot 4">
  <img src="screenshots/ss5.png" width="180" alt="Screenshot 5">
</p>

## Features

- **Live updates:** the wallpaper changes with each song and is restored when playback stops
- **Home and lock screen:** apply to Home, Lock, or Both, with separate looks for each
- **7 visual effects:** Original, Soft Blur, Square, Cover Card, Glass Card (frosted glass texture), Spinning CD (tilted vinyl disc), and Zoom Blur
- **Style options:** blurred, solid color, gradient, or art-only backgrounds, with dominant color extraction and an optional song title and artist overlay
- **Image enhancement:** upscales low-resolution art, adjusts saturation and contrast, and sharpens
- **Custom StackBlur:** pure Kotlin blur implementation that works on all API levels
- **Smooth crossfade:** optional fade between wallpapers
- **Original wallpaper backup:** pick and save your original home and lock wallpapers to restore later
- **Live preview:** preview and tweak effects before applying, and export wallpapers to `Pictures/WaveWall`
- **Auto-restart:** the listener restarts after reboot or app update
- **MIUI support:** shortcut to Xiaomi autostart settings

## How it works

`SpotifyListenerService` extends `NotificationListenerService` and watches active media sessions through `MediaSessionManager`. When a session is playing, it reads the title, artist, and album art from the session metadata, then hands them to `WallpaperController`. The controller uses `WallpaperMaker` to render the wallpaper and applies it with `WallpaperManager`. No Spotify API keys or login are needed, and it works with any media player that reports a media session.

## Tech

- Kotlin, Android (min SDK 26)
- NotificationListenerService, MediaSession, WallpaperManager
- Custom bitmap rendering (color matrix, sharpen kernel, StackBlur)

## Project structure

| File | Purpose |
|---|---|
| `MainActivity.kt` | Settings UI and current playback status |
| `PreviewActivity.kt` | Live preview, effect tweaking, export |
| `SpotifyListenerService.kt` | Detects playback and reads track metadata |
| `WallpaperController.kt` | Builds, crossfades, and applies wallpapers; restores originals |
| `WallpaperMaker.kt` | Generates wallpaper images and effects |
| `StackBlur.kt` | Fast CPU blur |
| `NowPlaying.kt` | Holds current track state |
| `Prefs.kt` | Persistent user settings |
| `BootReceiver.kt` | Restarts the listener on boot or update |

## Setup

1. Clone the repo: `git clone https://github.com/Kennedy07g/waveWall.git`
2. Open it in Android Studio and let Gradle sync.
3. Run it on a device running Android 8.0 or newer.
4. Open the app and grant **Notification access** so it can read what's playing.
5. Pick your original home and lock wallpapers (used for restoring), then turn WaveWall on.

On Xiaomi/MIUI phones, also enable Autostart for the app so it keeps running in the background.

## Permissions

`SET_WALLPAPER`, `BIND_NOTIFICATION_LISTENER_SERVICE`, `RECEIVE_BOOT_COMPLETED`, `INTERNET`, and storage/media read permissions for picking original wallpapers.

## License

MIT