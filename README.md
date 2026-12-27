<div align="center">

<img src="./.github/assets/logo.png" alt="AniZero logo" title="AniZero logo" width="80"/>

# AniZero

### Full-featured player and reader, based on [Aniyomi](https://github.com/aniyomiorg/aniyomi) and [Mihon](https://github.com/mihonapp/mihon).
Discover and watch anime, cartoons, series, and more – easier than ever on your Android device.

*Requires Android 8.0 or higher. There is also an app for Macs with Apple silicon and macOS 14 or newer.*

</div>

## Features

* Local reading and watching of content.
* A configurable reader with multiple viewers, reading directions and other settings.
* A configurable player built on mpv-android with multiple options and settings.
* Tracker support: [MyAnimeList](https://myanimelist.net/), [AniList](https://anilist.co/), [Kitsu](https://kitsu.app/), [MangaUpdates](https://mangaupdates.com), [Shikimori](https://shikimori.one), [Simkl](https://simkl.com/), and [Bangumi](https://bgm.tv/) support.
* Categories to organize your library.
* Light and dark themes, plus a custom one made from any color you like.
* Your own image as the app logo and home screen icon.
* Fast anime downloads over several connections, and one-tap downloads from torrent extensions.
* Copy the title, cover, description and episode names of an entry from another source, for example to show AniList's info on a torrent you download from Nyaa.
* Fuse several entries, like the single episodes on Nyaa, into one entry with all their episodes and downloads.
* Manga extension stores in the `index.pb` format.
* Schedule updating your library for new chapters/episodes.
* Create backups locally to read/watch offline or to your desired cloud service.

## Download

Tagged versions are on the [releases page](https://github.com/zerphyrz/AniZero/releases).

Every push is also built by GitHub Actions: open the [Actions tab](https://github.com/zerphyrz/AniZero/actions/workflows/build_push.yml), pick the latest run and download `AniZero-arm64-v8a` from its artifacts (`AniZero-universal` if your device isn't 64-bit ARM). Unzip it to get the APK.

AniZero installs next to Aniyomi. To move your library, create a backup in Aniyomi (*More → Data and storage*) and restore it in AniZero.

## AniZero for macOS

The Mac app is made from the same source code as the tablet version of the Android app: the same screens and settings, and it runs the same extensions. Backups of one can be restored in the other, and both find each other in the Streaming tab.

1. Open the `.dmg` and drag AniZero to the Applications folder.
2. It isn't signed by an Apple developer account, so macOS blocks the first start. Open *System Settings → Privacy & Security* and click *Open Anyway*, or run `xattr -cr /Applications/AniZero.app` in the Terminal.

A right click does what a long press does on Android, and Cmd+1 to Cmd+5 open the tabs. [`macos`](./macos) has its source code, `macos/package.sh` builds the `.dmg` on a Mac with Xcode's command line tools and JDK 21.

A few things work differently: a Mac can't open a hotspot from an app (it can join the one of a phone), other video players don't tell how far you watched, and some unusual extensions don't work.

## Adding extensions

Go to *Settings → Browse → Manga extension repos* (or *Anime extension repos*), tap *Add* and paste the link of the store, for example one that ends in `/index.pb`.

## Changing the app icon

**On your phone:** *Settings → Appearance → App icon* lets you pick any image. It's used as the logo inside the app and can be added to the home screen. Android doesn't allow apps to change their icon in the app drawer to an arbitrary image.

**In the app itself:** upload a square image (512×512 or bigger) named `app_icon.png` to [`app/src/customIcon/res/drawable-nodpi`](./app/src/customIcon/res/drawable-nodpi). The next build uses it as the real launcher icon.

## Signing

Builds are signed with a temporary debug key unless these repository secrets are set. With your own key, updates always install over the previous version.

| Secret | Value |
| ------ | ----- |
| `SIGNING_KEY` | Your keystore file, encoded as base64 |
| `KEY_STORE_PASSWORD` | Password of the keystore |
| `ALIAS` | Name of the key |
| `KEY_PASSWORD` | Password of the key |

## Credits

AniZero is a fork of [Aniyomi](https://github.com/aniyomiorg/aniyomi), which is based on [Mihon](https://github.com/mihonapp/mihon) and Tachiyomi. Thank you to [everyone who contributed](https://github.com/aniyomiorg/aniyomi/graphs/contributors) to them. The parallel downloads are based on those of [Animetail](https://github.com/Animetailapp/Animetail). The Mac app uses Android replacements of the [Suwayomi Server](https://github.com/Suwayomi/Suwayomi-Server) (in `macos/compat/src/suwayomi`, Mozilla Public License 2.0).

## Disclaimer

The developer(s) of this application does not have any affiliation with the content providers available, and this application hosts zero content.

## License

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project
Copyright © 2024 Aniyomi Open Source Project
Copyright © 2026 AniZero contributors

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>

