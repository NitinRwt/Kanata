# How anime streaming works

This explains how Kanata gets from a title on a source site to a video playing in the player, and how it recovers when a link or subtitle fails. Read it before changing a parser, an extractor or the player.

All paths are under `app/src/main/java/app/kanata/`.

## The pipeline at a glance

```mermaid
flowchart LR
    A[Source site<br/>AnimeParser] -->|loadEpisodes| B[Episode]
    B -->|loadVideoServers| C[VideoServer<br/>name + embed url]
    C -->|getVideoExtractor| D[VideoExtractor]
    D -->|extract| E[Videos + Subtitles<br/>signed stream links]
    E --> F[ExoplayerView<br/>ExoPlayer]
```

Each step narrows things down. A **source** is one anime site. It lists the **episodes** of a show. Each episode is offered on several **servers** (for example "SUB - HD-1"), and each server is a player page hosted somewhere. An **extractor** knows how to read one kind of player page and pull out the real video links and subtitle files. The **player** plays one of those links.

## The pieces

| Piece | File | What it does |
|---|---|---|
| Source list | [`parsers/AnimeSources.kt`](../app/src/main/java/app/kanata/parsers/AnimeSources.kt), [`parsers/SourceRegistry.kt`](../app/src/main/java/app/kanata/parsers/SourceRegistry.kt) | The built-in sources plus any the user added. A source is a `SiteType` (a site theme, such as the HiAnime theme) plus a link, so one parser serves every mirror of that theme. |
| Parser | [`parsers/AnimeParser.kt`](../app/src/main/java/app/kanata/parsers/AnimeParser.kt), `parsers/anime/*.kt` | Searches the site, lists episodes, lists an episode's servers, and picks the extractor for each server. |
| Extractor | [`parsers/VideoExtractor.kt`](../app/src/main/java/app/kanata/parsers/VideoExtractor.kt), `parsers/anime/extractors/*.kt` | Reads one host's player page (MegaPlay, EchoVideo, DoodStream…) and returns `Video`s and `Subtitle`s. |
| Episode | [`anime/Episode.kt`](../app/src/main/java/app/kanata/anime/Episode.kt) | Holds the extracted servers for one episode (`extractors`), which one is selected, when the links were fetched (`linksLoadedAt`), and links the user pasted (`ownLinks`). |
| View model | [`media/MediaDetailsViewModel.kt`](../app/src/main/java/app/kanata/media/MediaDetailsViewModel.kt) | Runs extraction (`loadEpisodeVideos` for every server, `loadEpisodeSingleVideo` for one) and hands the episode to the player through the `getEpisode()` LiveData. |
| Server picker | [`anime/SelectorDialogFragment.kt`](../app/src/main/java/app/kanata/anime/SelectorDialogFragment.kt) | The bottom sheet for choosing a server, or for loading the default server automatically. Also where "Your link" is pasted. |
| Player | [`anime/ExoplayerView.kt`](../app/src/main/java/app/kanata/anime/ExoplayerView.kt) | Builds the ExoPlayer media item, plays it, and handles every failure described below. |
| Subtitle picker | [`anime/SubtitleDialogFragment.kt`](../app/src/main/java/app/kanata/anime/SubtitleDialogFragment.kt) | Lists subtitle tracks. Its `resolveSubtitle()` decides which track plays, and the player uses the same function. |

## Playing an episode, step by step

1. **The user taps an episode.** `MediaDetailsViewModel.onEpisodeClick()` opens the server picker.
2. **The picker loads servers.** It first calls `Episode.dropExpiredLinks()`, then takes one of two paths:
   - **Default server set** (the user ticked "Make default" earlier): only that server is extracted, via `loadEpisodeSingleVideo` → `AnimeParser.loadSingleVideoServer`. This is the fast path.
   - **No default:** every server is extracted in parallel via `loadEpisodeVideos` → `AnimeParser.loadByVideoServers`. Servers appear in the list as they finish. A server that throws or returns no videos is skipped quietly.
3. **A server is chosen.** The picker sets `episode.selectedExtractor` and `selectedVideo`, then starts `ExoplayerView` (or, inside the player, posts the episode to it).
4. **The player receives the episode** in its `getEpisode()` observer, releases any previous player and calls `checkThenInitPlayer()`.
5. **`initPlayer()` builds the media item.** That's the selected video's URL and MIME type (HLS, DASH or MP4), plus the chosen subtitle. Every request goes through one OkHttp data source that sends the app's default headers and the video's own headers (usually a `referer`). Video data is cached on disk by `VideoCache` (300 MB, least recently used first).
6. **Near the end of an episode,** when progress passes the "watched" percentage, the player **preloads** the next episode's links in the background, so pressing next is instant.

## Why links fail

Stream links are **signed and short-lived**. The URL an extractor returns usually carries a token that the CDN stops accepting after some time. Once it does, the CDN answers with an HTTP 4xx error, usually 403. Waiting or retrying doesn't help: the only fix is to extract that server again.

Links go stale in normal use:
- links preloaded for the next episode, then played much later
- an episode left paused for a long time
- servers extracted for the picker, with one picked after the others have aged

The player therefore treats every extracted link as perishable and has several layers of defence, cheapest first.

## How the player recovers

```mermaid
flowchart TD
    S[Episode handed to the player] --> X{Links older than<br/>30 min?}
    X -->|yes| R0[Dropped, extracted again<br/>when the picker or next episode opens]
    X -->|no| P{Links older than<br/>2 min?}
    P -->|yes| Q[Probe: request the first byte]
    P -->|no| PLAY[Play]
    Q -->|answers| PLAY
    Q -->|4xx| RL
    PLAY -->|network error| N{Retried 3 times?}
    N -->|no| PLAY
    N -->|yes| RL
    PLAY -->|4xx error| RL[Relink: extract the same<br/>server again, resume]
    RL -->|works| PLAY
    RL -->|fails again| NS[Next server: extract all servers,<br/>try one that hasn't failed]
    NS -->|found| PLAY
    NS -->|none left| PK[Open the server picker]
```

| Layer | Where | What it does |
|---|---|---|
| **Expiry** | `Episode.dropExpiredLinks()` | Links older than `LINK_LIFETIME` (30 min) are thrown away before the picker or an episode change can use them. This is a guess at how long links live. A wrong guess only costs one of the layers below. |
| **Probe before playing** | `ExoplayerView.checkThenInitPlayer()`, `isDead()` | If the links are older than `FRESH_LINK` (2 min), the player first requests the first byte of the video URL, with a 5 s limit. A 4xx error means dead, so it goes straight to relink. 429 (rate limited), 416 (byte range refused) and network failures count as alive, and the player's own retries handle them. |
| **Fail fast** | `ExoplayerView.loadErrorPolicy` | ExoPlayer normally retries a failed load 6 times, which takes about 15 s. A 4xx error (except 429) isn't retried at all, because it won't recover. Other errors keep the normal retries. |
| **Network retries** | `onPlayerError()` | A connection failure or timeout is retried up to 3 times from the same position before going further. A bad HTTP status skips this. |
| **Relink** | `ExoplayerView.relink()` | Extracts the **same** server again and resumes at the saved position. This happens once per playback, and the allowance resets when a video reaches the ready state. A pasted link is reloaded from what the user pasted. |
| **Next server** | `ExoplayerView.nextServer()` | Extracts every server again (they're as old as the dead one), adds the pasted links, and picks the first server that hasn't failed for this episode. Servers of the same kind come first: after "SUB - HD-1" fails, "SUB - …" servers are tried before "DUB - …". Failed servers are remembered per episode. |
| **Picker** | `sourceClick()` | The user chooses. This only happens when no server worked. |

Every automatic step saves the playback position first and sets `changingServer`, so the video resumes without the "Continue from…?" prompt.

## Subtitles

Extractors return subtitle tracks as `Subtitle(language, url, type)`.

- **Format.** If an extractor doesn't give a type, `SubtitleType.fromUrl()` guesses it from the file extension: `.srt` → SRT, `.ass`/`.ssa` → ASS, anything else → WebVTT. The type matters because ExoPlayer can't parse an SRT file as WebVTT, and that failure is silent: no subtitles appear and no error is shown.
- **Which track plays.** `resolveSubtitle()` uses the language saved for this anime ("none" turns subtitles off), then the track picked for this episode, then English as the fallback. English is matched loosely ("English", "English - CC", "eng", "en-GB"), because servers label it in many ways. The subtitle picker uses the same function, so it always highlights the track that is really playing.
- **Loading.** The track is attached to the media item as a forced side-loaded subtitle.
- **Failure.** A subtitle that fails to load isn't retried (see the load policy above). `onPlayerError()` recognises the failed URL as a subtitle, drops the subtitle, shows "Couldn't load subtitles, playing without them" and keeps the video playing from the same position.

## Pasted links ("Your link")

In the server picker, the user can paste a direct `.m3u8`/`.mp4` link or a player page from a supported host. It becomes a `DirectLink` extractor, added to `episode.extractors` **and** to `episode.ownLinks`.

`ownLinks` is kept apart because `extractors` is thrown away whenever links expire or a server dies. Each time the full server list is extracted again (`MediaDetailsViewModel.loadOwnLinks()`), the pasted links are loaded again from what the user pasted and added back. That also refreshes a pasted player page, whose video link expires like any other.

## Caching

There are two caches, and they serve different purposes:

- **HTTP client cache** ([`Network.kt`](../app/src/main/java/app/kanata/Network.kt)): `client.get()` caches every response for **6 hours by default**. That suits search results and episode lists. It is wrong for anything that returns stream links, which would hand out a link that expired hours ago.
- **Video cache** (`VideoCache`): the player's on-disk cache of video data, keyed by URL.

## Writing an extractor

1. **Pass `cacheTime = 0`** on every request that leads to a stream link: the player page, the "get sources" call, decryption keys. Otherwise the 6-hour cache serves dead links.
2. **Put the headers the CDN needs** (usually `referer`) on the video's `FileUrl`. The player sends them with every video request.
3. **Set the subtitle `type`** if the subtitle URL has no file extension. Otherwise it is treated as WebVTT.
4. **Return an empty `VideoContainer`** rather than throwing when the page has nothing. Either way the server is skipped, but returning empty is clearer.
5. **Name servers `"<KIND> - <name>"`** (for example `"SUB - HD-1"`) in the parser's `loadVideoServers`, as AniWatch and HiAnime do. Automatic failover uses the part before `" - "` to stay on sub or dub.
6. **Route the host** to your extractor in the parser's `getVideoExtractor`. If a pasted link should support the host too, route it in `DirectLink` as well.

## Settings you can tune

| Constant | Where | Default | Effect |
|---|---|---|---|
| `LINK_LIFETIME` | `anime/Episode.kt` | 30 min | Age at which extracted links are thrown away |
| `FRESH_LINK` | `anime/ExoplayerView.kt` | 2 min | Links younger than this play without the probe |
| Probe timeout | `ExoplayerView.probeClient` | 5 s | How long the probe waits before treating the link as alive |
| Load retries | `ExoplayerView.loadErrorPolicy` | 6 | Retries for errors that aren't 4xx |
| Network retries | `onPlayerError()` | 3 | Player-level retries for connection failures and timeouts |

## Known gaps

- **Android TV** ([`tv/TVMediaPlayer.kt`](../app/src/main/java/app/kanata/tv/TVMediaPlayer.kt)) has its own player and doesn't use any of the recovery above yet.
- **Subtitle requests send the video's headers**, not the subtitle's own `FileUrl` headers. Today's extractors give both the same headers, but a subtitle CDN that needs different ones would fail.
- **The probe checks only the URL the player opens first.** For HLS that is the playlist. A CDN that signs only the segments passes the probe and is caught later by fail-fast and relink.
- **The default-server path loads one server only**, without the pasted links. They come back as soon as the full list is extracted (when the picker opens or failover runs).
