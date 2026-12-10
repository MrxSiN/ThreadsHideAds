# Threads Hide Ads v2.2.0

## Settings inside Threads

Threads' own **Settings** page now has a **Threads Hide Ads** row above *More settings*. It opens a page of switches; each applies to what Threads does next.

### Added

- On by default: additional ad-cache hooks, native ad detection, remove advertising ID, disable analytics.
- Off by default: disable swipe to Search, remove link tracking, block screenshot detection, open links externally, pure black dark mode, exact post timestamps, maximum image quality, hide ghost-post bubbles, hide suggested accounts, hide suggested threads, disable video autoplay.
- Comment spam filter (off by default): hides replies with a link or any of your filter words.
- Save photos and videos (off by default): a Download row under Copy link in a post's menu saves its photo, video, every carousel page, or the media of the post it quotes or reposts.
- Trendshift achievements in the README.

### Changed

- Threads 457 and 458 support; one-item feed cache writes and inserts are filtered, with Threads' own ad check as a second signal (closes the "Recommended For You" request in #2 through Hide suggested accounts).
- Where each hook was found is kept per Threads build: on Threads 458 the background discovery after initialization fell from about 2.3 s to 13 ms on later starts.
- No Threads class name is hardcoded in a hook; schema classes fall back to their JSON parsers, found by their keys.

### Verified

- EXECUTED on Pixel devices, Android 17, Vector, Threads 458.0.0.54.164 (debug builds of this code): the Settings row and page, switch storage, the comment spam filter's link and word paths and every Download case (photo, video, carousel, mixed carousel, quoted post). The Settings row draws without the Meta logo (2026-12-10).
- EXECUTED: JVM tests, generated-file check, static project checks, debug build.
- NOT RUN: hide suggested accounts and threads acting on a device (none came up in testing); this signed release APK on a device; LSPatch, 32-bit and x86 devices.

### Version metadata

- Version name: `2.2.0`
- Android version code: `10`
- Git tag: `v2.2.0`
- APK filename: `ThreadsHideAds-v2.2.0.apk`

### Updating

Install over v2.1.0. With hot reload the update applies to a running Threads; otherwise force-stop and reopen Threads once, then open Settings to find the Threads Hide Ads row.
