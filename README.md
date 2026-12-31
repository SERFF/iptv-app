# IPTV Player for Android TV

A lightweight, open-source IPTV player for Android TV 10+, built natively in
Kotlin with Compose for TV and Media3/ExoPlayer. Plays live channels, movies
and series from **M3U** playlists and **Xtream Codes** providers, with a
remote-friendly UI, optional EPG, and optional TMDB metadata enrichment.

Originally tuned for the **Formuler Z10 Pro Max**, but runs on any Android TV
device with API 29 or higher.

> **Disclaimers.** This project is an independent community app, **not
> affiliated with or endorsed by Formuler**. "Formuler" and "Z10 Pro Max" are
> trademarks of their respective owners. The app is a media player — it ships
> no channels, no streams and no credentials. You are responsible for the
> legality of the sources you connect to it. Piracy is not supported.

## Features

### Sources
- **M3U / M3U8** playlists (extended format with `tvg-*` and `group-title`).
- **Xtream Codes** accounts (live, VOD, series) via a typed Retrofit client.
- Unified `Channel` model (`TV`, `MOVIE`, `SERIES`) so the rest of the app
  doesn't care where the data came from.
- Headers per channel (`#EXTVLCOPT`, or behind the address) and catch-up for M3U playlists.
- Local Room cache with ETag / Last-Modified awareness — refreshes fire only
  when the upstream playlist actually changed.
- Manual refresh and optional scheduled nightly refresh via WorkManager.

### Live TV
- Category rails, recently watched channels and an "All channels" grid.
- D-pad navigation, Play/Pause, Channel Up/Down, numeric channel entry.
- Audio track and subtitle selection, with adjustable subtitle delay.
- Stream stats overlay (resolution, bitrate, codec, buffer, dropped frames).
- Now/Next from XMLTV EPG when the provider exposes it (for M3U: the guide named
  in `x-tvg-url`, also as `.gz`), plus a TV guide with
  reminders and replay for channels with an archive.
- Reconnects by itself when a live stream drops or ends; if it stays down, offers the same
  channel in another quality.
- Pause live TV for up to half an hour and go on where you were (not for HLS streams).
- Optionally opens straight on the channel you watched last.
- Sleep timer (30, 60 or 90 minutes, or after this episode) that fades out and stops.
- Add a channel to your favourites while watching it.

### Movies & Series (VOD)
- Dedicated detail screens for movies and for series (seasons → episodes).
- Resume playback per profile, with a "Continue watching" rail on the home
  screen. After an episode, the next one is waiting there.
- Playback speed from 0.75× to 1.5×.
- Search across channels, films, series and what is on TV; a programme that
  starts later can be given a reminder right there.
- "My list" favourites and a "Related" rail on detail pages.
- Recent-search history and on-screen voice input (where the device supports
  it).

### Profiles
- Multiple user profiles with illustrated avatars, each with its own favourites, watch progress and
  recent searches. A `default` profile is seeded so single-user setups need no
  configuration.
- Kids profiles hide adult categories. A PIN keeps children out of Settings and
  the other profiles; it is stored as a salted hash and locks after five wrong
  attempts.

### Backup
- Save profiles, favourites, watch progress and settings to your phone and put them back. The
  provider login is left out unless you ask for it.

### TMDB enrichment (optional)
- Posters, overviews, popularity ranking and a "Popular now" rail.
- Entirely optional — without a TMDB token the feature silently disables and
  the rest of the app keeps working.

### Player
- Media3 / ExoPlayer with HLS, DASH and progressive TS support.
- Adaptive playback with explicit audio-capability detection for the set-top
  box's HDMI audio path.
- Configurable aspect ratio (Fit / Fill / Zoom).
- Media session, so the assistant and the TV's own remote can pause and change channel.
- Remote-friendly overlay panels for audio, subtitles and info, all reachable
  through the coloured remote buttons.

## Requirements

| | |
|---|---|
| Device | Android TV 10+ (API 29), D-pad remote |
| JDK to build | Any JDK 17+ to start Gradle; the build itself runs on JDK 21, which Gradle downloads when it isn't installed |
| An IPTV source | An M3U URL **or** Xtream Codes credentials |
| TMDB token | Optional — only for posters & metadata |

## Building

Copy `local.properties.example` to `local.properties` and point `sdk.dir` at
your Android SDK (the file is git-ignored, so secrets stay local). Then:

```sh
./gradlew assembleDebug assembleRelease
# APKs: app/build/outputs/apk/{debug,release}/
```

Use the release build on the TV: it is smaller and noticeably smoother than the
debug build. Both are signed with your local debug key, unless you add your own
release key to `local.properties`:

```
RELEASE_STORE_FILE=/absolute/path/to/iptv-release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=iptv
RELEASE_KEY_PASSWORD=...
```

Create one with `keytool -genkeypair -v -keystore iptv-release.jks -alias iptv
-keyalg RSA -keysize 4096 -validity 10000` and keep it, with its password, in a
safe place outside the repository: without it Android refuses every later update.

Run the unit tests:

```sh
./gradlew test
```

### TMDB token (optional)

To enable poster and metadata enrichment, get a TMDB **v4 API Read Access
Token** from <https://www.themoviedb.org/settings/api> and add it to
`local.properties` (git-ignored):

```
TMDB_BEARER_TOKEN=eyJhbGciOi...
```

Without a token the app behaves identically except TMDB-powered rails and
artwork are hidden.

### Crash reports (optional)

Set `LENTRY_DSN` in `local.properties` to the DSN of a Lentry or Sentry project
to receive crashes and hangs. Leave it empty to send nothing. Reports carry no
user data; stream addresses and logins are filtered out on the device.

### Checking for a new version (optional)

Set `UPDATE_URL` in `local.properties` to let the app look whether a newer version
exists. It does not install anything yet; see [docs/bijwerken.md](docs/bijwerken.md).

## Installing on an Android TV device

1. Enable **Developer options** on the TV (Settings → Device Preferences →
   About → tap Build seven times) and turn on **ADB debugging** under
   Developer options.
2. Note the device IP (Settings → Network).
3. From your dev machine, after building both APKs:

   ```sh
   scripts/installeer-op-tv.sh <tv-ip>
   ```

   The script updates the app in place. If the TV has a debug build signed with
   another key, which Android refuses to update, it first backs up profiles,
   favourites and settings to `build/tv-backup/`, asks for confirmation,
   reinstalls and puts everything back. That backup contains your provider
   password, so delete it once everything works.

   On macOS, `adb` needs access to the local network: System Settings →
   Privacy & Security → Local Network.

## First run

On first launch the welcome screen shows a QR code: scan it with a phone on the
same Wi-Fi and fill in your source there, or choose to type it on the TV. The
phone form runs on the TV itself, only while that screen is open, behind a
random address. Wi-Fi traffic to it is not encrypted, so use a network you
trust. The channel list is fetched, cached locally, and from
then on the app opens directly to the home screen.

Useful tips:

- A USB keyboard paired to the TV saves a lot of D-pad typing when entering
  URLs or credentials.
- On-screen text fields also accept `adb shell input text "..."` from a
  connected dev machine.
- Additional profiles can be created under Settings → Profiles.

## Tech stack

- **Kotlin** + **Coroutines** / **Flow**
- **Jetpack Compose** + **Compose for TV** (`androidx.tv.foundation`,
  `androidx.tv.material`)
- **Media3 / ExoPlayer** (HLS, DASH, TS)
- **Room** for the catalogue and watch-progress cache
- **Retrofit** + **kotlinx.serialization** for Xtream and TMDB APIs
- **OkHttp** (shared across Retrofit and Coil)
- **WorkManager** for the scheduled refresh
- **DataStore (Preferences)** for settings
- **Coil** for image loading

The app intentionally avoids dependency-injection frameworks — `IptvApp`
doubles as a small service locator.

## Project structure

```
app/src/main/java/nl/vanvrouwerff/iptv/
  IptvApp.kt                    Application class: service locator, Coil
                                config, refresh scheduler wiring
  MainActivity.kt               Compose root + route host (Splash / Welcome /
                                Channels / Settings / Profiles /
                                MovieDetail / SeriesDetail)
  player/
    PlayerActivity.kt           ExoPlayer + PlayerView, D-pad key handling,
                                resume persistence
    PlayerScreen.kt             Compose layer around PlayerView
  data/
    Channel.kt                  Unified domain model (TV / MOVIE / SERIES)
    m3u/M3uParser.kt            Extended M3U / M3U8 parser (unit-tested)
    xtream/                     Retrofit API + DTOs (live, VOD, series)
    epg/XmltvParser.kt          XMLTV parser for now/next
    tmdb/                       TMDB API client, matchers, popular repo
    series/SeriesRepository.kt  Seasons and episodes, cached per series
    remote/                     Shared OkHttp setup, network error messages
    db/                         Room entities, DAOs, mappers
    settings/                   DataStore-backed settings + SourceConfig
    repo/                       PlaylistRepository abstraction,
                                refresh use case, scheduler and WorkManager
                                worker
  ui/
    theme/                      Compose theme, shared focus style
    components/                 Buttons, text field, logos, transitions
    parental/                   PIN pad
    guide/                      TV guide
    splash/                     Splash screen
    wizard/                     First-run welcome flow
    settings/                   Settings screen + VM
    profiles/                   Profiles screen + VM
    channels/                   Home screen: rails, search, favourites
    detail/                     Movie detail screen + VM
    seriesdetail/               Series detail screen + VM
```

Unit tests live under `app/src/test/`. The M3U parser has the most coverage;
the rest of the codebase leans on manual exploratory testing on the device.

## Known limitations

- **Cleartext HTTP is enabled app-wide** because many IPTV providers still
  serve plain HTTP. See
  [`network_security_config.xml`](app/src/main/res/xml/network_security_config.xml).
- **Compose for TV is on `1.0.0-alpha10`.** A known focus-search crash inside
  the episode list is swallowed in `MainActivity.dispatchKeyEvent`; it goes
  away when the Compose BOM can be bumped.
- **TMDB matching is best-effort** based on title and year; uncommon
  releases may stay without artwork.
- **No DRM, no PVR, no Chromecast.** These are deliberately out
  of scope.

## Contributing

Issues and pull requests are welcome. Because this started as a personal
project:

- Keep dependencies light — the service-locator approach is intentional.
- Prefer small, focused PRs with a short description of the user-visible
  behaviour.
- Changes that touch the player or the catalogue refresh logic should be
  tested on real hardware; the emulator does not faithfully reproduce
  Android TV's D-pad focus or HDMI audio behaviour.
- New parser logic should ship with unit tests; see
  `app/src/test/.../M3uParserTest.kt` for the style.

## Acknowledgements

- [Media3 / ExoPlayer](https://developer.android.com/media/media3) for the
  playback stack.
- [The Movie Database (TMDB)](https://www.themoviedb.org/) for metadata and
  artwork — used under their API terms of use. This product uses the TMDB
  API but is not endorsed or certified by TMDB.
- The Android TV and Compose for TV teams for the underlying UI primitives.

## License

Licensed under the [Apache License 2.0](LICENSE). You may use, modify and
distribute this code within the terms of that license.
