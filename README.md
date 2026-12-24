# Cinora Stream

A lean, multi-source streaming fork of **Cinora 1.3 Dopamine** (GPL-3.0).

Built to be a focused streaming player where **every site you toggle ON in Settings drives the Home feed, search, channels/artists, comments, recommendations, and playback directly** — with zero Google Play Services, zero tracking, and zero unrelated bloat.

## Changes from Cinora 1.3

### Removed
- **Study mode & Clean Board** (including `tensorflow-lite` and all bundled study JSONs)
- **Binge Buddy** (series auto-tracking & episode notifications)
- **Reco** (on-device recommendation/taste engine & `FeedPrepJob`)
- **Equalizer / MusicFx** (`MODIFY_AUDIO_SETTINGS`, `EqualizerSheet`, `SystemSoundFx`)
- **Together mode** (watch-party relay, `MovieNightReceiver`, `RECORD_AUDIO`)
- **Telegram / TDLib** (`TdApi.java`, `Client.java`, `TelegramManager`, `TelegramSheets`)
- **Smart Pause** (CameraX, `CAMERA` permission, **Google Play Services ML Kit Face Detection** — making the fork genuinely Play Services-free)

### Kept
- Core streaming player (Media3 / ExoPlayer 1.5.1, HLS/DASH, PiP with background audio button, seek previews, chapters, dual subtitles, glass subtitles, lyrics, gestures, clip & share)
- Visual extras (Ambience scenes, custom seek bars/sliders, Looks/Packs)
- Downloads (`DownloadManagerEngine`, `SmartDownloads`, `media3-muxer` for 4K/8K AV1/VP9)
- Library, History, Playlists, Subscriptions, Shorts, DLNA/UPnP Casting
- Community data extras (SponsorBlock, Return YouTube Dislike, DeArrow)
- Privacy features (Incognito, App lock, Kids lock, local-only crash reports, proxy, site security checks)

### Upgraded Multi-Source Streaming Engine
- **Sources enabled permanently (`Features.ADDONS = true`)** and promoted to the top of **Settings → Sources and account → Sites and sources**.
- **Instant feed refresh:** Toggling any site ON/OFF in Settings immediately resets feed pagination, un-hides it on Home, and reloads the feed & search.
- **Home Source Chips:** Horizontal chip bar at the top of Home (`All sources` + every enabled site + `Sources` shortcut).
- **Optional 18+ source category gate:** User-installed plugins tagged with `// @adult true` or an `Adult`/`18+`/`NSFW` category are no longer deleted on startup. They stay hidden until you toggle **Settings → Sites and sources → Show 18+ sources**. (No explicit adult scrapers are bundled into this repository.)
- **Separate app ID (`app.cinora.stream`)** so it installs cleanly alongside Cinora.

## JavaScript Plugin API

Cinora Stream runs user-added `.js` site plugins inside a sandboxed **QuickJS** runtime (`JsPluginEngine`) with domain-allowlisted `http.get(url)` / `http.getH(url, headersJson)`.

### Metadata header tags
```js
// @name Example Site
// @id org.example.site
// @version 1.0.0
// @author Community
// @description Streams videos with full metadata
// @domains example.com, cdn.example.com
// @category Video
// @adult true        // optional: gates behind Settings -> Show 18+ sources
// @login https://example.com/login   // optional
```

### Supported hooks
| Function | Returns | Purpose |
|---|---|---|
| `home(page)` | `MediaItem[]` | Site's home/trending feed |
| `search(query, page)` | `MediaItem[]` | Search results (required) |
| `getStream(url)` | `string` or `QualityVariant[]` | Playable stream URLs (`label`, `url`, `audioUrl?`, `headers?`, `audio?`) (required) |
| `getInfo(url)` | `InfoObject` | Enriches playback with `creator`, `creatorUrl`, `creatorAvatar`, `actors`, `description`, `views`/`viewCount`, `uploaded`, `subtitles`, `chapters`, `comments` |
| `related(url, page)` | `MediaItem[]` | Site-native recommendations / Up Next |
| `comments(url, page)` | `Comment[]` | Video comments (`id`, `author`, `text`, `published`, `likes`, `avatar`, `pinned`, `hearted`, `byCreator`, `replyCount`, `repliesKey`) |
| `replies(repliesKey, page)` | `Comment[]` | Threaded replies for a comment |
| `browse(url, page)` | `MediaItem[]` | Channel / artist / performer videos |
| `getChannel(url)` | `ChannelHeader` | Optional channel/artist header (`name`, `avatar`, `banner`, `subscribers`/`followers`, `description`, `tabs`) |
| `subtitles(url)` | `SubtitleTrack[]` | Captions (`label`, `lang`, `url`, `mimeType?`) |
| `chapters(url)` | `Chapter[]` | Video chapters (`title`, `startMs` or `start`) |

`MediaItem` supports: `id`, `title`, `url`, `thumb`, `preview`, `duration`, `isShort`, `creator`/`artist`, `creatorUrl`/`channelUrl`, `creatorAvatar`/`avatar`, `actors` (`[{name, url}]`), `views`/`viewCount`, `uploaded`/`published`, `description`, `category`.

## License

GNU General Public License v3.0 — see [LICENSE](LICENSE).
