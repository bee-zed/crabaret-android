# Crabaret for Android

The app for watching films and series from a [Crabaret server](../crabaret-server), or another server that follows the Jellyfin API. Screens are native (Kotlin, Compose); the player is Media3. The look follows the web app's `tokens.scss`.

Crabaret is a separate project and is not made or endorsed by the Jellyfin team.

**State: early version, 0.3.2.** Tested on one phone, a Galaxy A20e with Android 11.

**Licence:** GNU General Public License, version 2 or (at your option) any later version, see `LICENSE`. The finished programs also contain parts under the Apache License 2.0, which fits with version 3 but not with version 2, so they are shared under version 3 (`LICENSE-GPL-3`).

## What works
- Finding servers on the Wi-Fi and on the phone itself, typing an address, signing in and out
- Two lists of servers: the ones used before, and the ones found now. Each shows what kind of server it is and its version. Long lists show three, and "Show all" opens the whole list with a search
- A check at each start that app and server fit together, and the server's web version inside the app when they do not (see "App and server versions")
- Looking for a newer version of the app once a day, and installing it after a press (see "Updates")
- About: version, licence, source, and all parts with their licences
- Home, libraries with sorting, film and series pages, seasons, search, favourites
- With Crabaret Server 0.5.0 or later, Home also has the rows the server proposes (genres, a decade, short films and more), below the others. They take the place of the app's own rows by genre, and the server's row of favourites is left out where the app shows "My favourites". A tap on the name of a row shows all of it, where the server can list that. Other servers are not asked, or say that they have none, and Home is as before
- Until a picture is there, a blurred likeness of it stands in its place, when the server sends one (BlurHash: Jellyfin, and Crabaret Server from 0.4.6). Title logos, faces and the pictures offered by Identify have none
- A series lists its seasons; each season has a page of its own, with arrows to the one before and after and a list to jump to any. The page of an episode leads to the ones before and after it, across seasons
- What was begun shows "Resume" with "Start from the beginning" beside it, on Home and on every page
- Marking as watched and as not watched: a film, an episode, a season or a whole series. It asks first when more than three episodes change
- Selecting several episodes, films or series (press and hold, or "Select" behind the three dots), marking them, and "Undo"
- Identify, "Open in another app" and other things rarely wanted are behind the three dots
- Identify, for administrators: finding the right film or series by name, year, or its number at TheMovieDb or IMDb, with or without new pictures. What was typed stays when nothing is found or something goes wrong. A server that cannot do it says so
- Playing files as they are, HLS, DASH (the server gives matching HLS lists), and films the server converts
- Resume, next episode, subtitles, choice of sound, quality and speed, favourites, a small window (picture in picture), a lock against touches
- Previous and next episode, across seasons. "Previous" always goes straight to the episode before, also from headsets and keyboards, and never to the start of the one that plays. Both open an episode where it was left. At the ends of a series they are dimmed; a film has neither
- A wide film opens sideways and a tall one upright. Settings, Playback, "Direction of the picture" changes that: follow the phone, always upright, or always sideways
- A button turns the picture by hand. Neither the sensor nor the phone's own rotation lock undoes it, and it holds for the next episodes until the player closes. Sideways, the picture still goes both ways round
- Full screen shows the whole picture as large as possible and cuts nothing off. "Zoom to fill" under More does cut off the edges, for this film and the next episodes
- When the film ends, with the speed it plays at. A tap on the length shows the time left instead, and the app remembers that
- Playing on with the screen off, and the sound going on in another app: two settings, off at first. The notification and the lock screen then have the controls. The film ends and the converter is free again after Back, after swiping the app away, or when it has stood still for nine and a half minutes without a screen; the place is kept each time
- Chapters: gaps in the line, a list, and the name while a finger moves along the line. The server reads them from MKV and MP4 files
- Pictures while a finger moves along the line: the film itself shows the nearest whole picture. Nothing is made or stored by the server, which only sends a small part of the file. While the server converts a film there are none, because each jump would make it start again: then only the time and the chapter are shown
- Sleep timer: 5 to 90 minutes, or the end of this film or episode. The sound fades and the place is kept
- Picture subtitles (PGS from Blu-ray, VobSub from DVD) when the phone plays the file itself
- Making an account, or the first account of a new server, when the server allows it. New people can have to wait until an administrator approves them and chooses their folders, under Settings, Users
- Quality lists only what is real: the sizes a film comes in, or the smaller ones the server can make (720p, 480p, 360p)
- Moving a finger up or down over the film: brightness on the left half, volume on the right. The brightness belongs to the player; the phone's own is back afterwards. Can be turned off
- Playing in another app, such as VLC or MX Player: always (Settings, Playback, Player), or once from the page of a film
- Settings, in one list with the same names as in the web app: first your own, then the server's, which only administrators see
- A start that never comes ends in a message after a minute at most, and can be cancelled before. Leaving during the start gives the server's converter back, and the place in the film is kept
- Dark and light theme. Pictures of films and the player stay dark in both
- Home, the list of libraries, a library's first part and the pages of films, series and seasons are kept on the phone: they open at once with what they showed last, then take what the server says now. When the server cannot be reached, a line at the top says so and has "Try again". Each person on each server has their own, kept for 30 days at most and 5 MB together, and deleted on signing out
- Pictures are kept up to 120 MB, or what you choose; those not looked at for 30 days are deleted. Settings, Display shows the space used and has "Clear"

## Settings
| Section | Kept where |
| --- | --- |
| Display (theme, space for kept pictures), Playback: quality, player, direction of the picture, swiping, leaving a film, screen off; whether the player shows the length or the time left | On this phone |
| Playback: sound language, next episode; Subtitles; Home screen; Profile: name, email, password | On the server, for the person. Other Jellyfin apps share them |
| General, Users, Libraries (with the key for posters), Converting films | On the server, for everyone |

General, Libraries and Converting films use `/Crabaret/Settings`, which only a Crabaret server has. On a Jellyfin server they are left out; Users stays, and the rest is in the web app.

The Jellyfin version this was checked against (development code of December 2026) lets only administrators save their own settings and password. For others the app takes the change back and shows the server's message. Jellyfin 10.11.11 has no such limit.

On a Crabaret server a person has a username to sign in with, a display name and, if they like, an email address. People change the last two under Profile; administrators change all three under Users. A Jellyfin server has one name for both, so the app shows one there. The key for posters never comes back from the server, so the app can only say that there is one.

The app chooses the sound and the subtitles itself when a film starts, from the person's settings and with Jellyfin's rules (`Tracks.kt`), because Crabaret Server does not look at them. As on Jellyfin, "Default" also turns on subtitles that lie beside the film in a file of their own. Subtitles that are pictures are never chosen by themselves, since some servers would have to convert the film for them.

Another app gets a link that opens one film for twelve hours, without the person's sign-in in it (`Outside.kt`). The server converts nothing for it. Subtitles in files of their own go with it, opened by the same link: MX Player gets them and shows the one your settings choose. VLC takes none from the network, so it only shows those inside the film. A server that does not know this yet refuses, and the film goes without them. MX Player and VLC report where the person stopped, and the place is kept.

## What does not, yet
- Limits for users other than administrator or not; the settings only a Jellyfin server has: use its web app
- Downloads, casting, music
- Picture subtitles inside M2TS and MTS films
- Sound in a format the player does not know, such as 5.1 AC-3 written the long way in an AVI: the app says so and offers another app
- Picture subtitles while the server converts the film; the look of ASS subtitles
- Being signed in to more than one server or user at a time. Used servers are remembered, but changing means signing in again
- Updating the server from the app: it only says how
- Downloading files in the web version inside the app: use a browser
- A film that was recorded with the phone turned may open sideways for a moment first, because the server does not say that it is turned
- Languages other than English; the font covers Western European letters, others use the phone's own
- TV and tablet layouts

## App and server versions
`Match.kt` has two numbers: `API`, the version of the Crabaret interface the app was built for, and `NEEDS`, the oldest one it still works with. The server says its own two at `/Crabaret/Version`, without a sign-in.

| The server | What the app does |
| --- | --- |
| Needs a newer app, or is older than `NEEDS` | Says which of the two is too old, and offers the server's web version. The choice is remembered for this server and version, and checked again at each start |
| Is older, but still works | One note, once for each server version |
| Is newer, and still accepts this app | Nothing |
| Is a Jellyfin server | No check |
| Gives no clear answer, for example without network | Nothing. The last clear answer stays |

The web version is a web view that only loads from this server. It gets no access to the phone's files and nothing to call in the app. The sign-in is handed over once, on an empty page of the same server, never in an address. Its data is removed at sign-out, with another server, and when app and server fit again. It needs Android System WebView 105 or later; otherwise the browser opens.

## Updates
On at first, and can be turned off under Settings, About and updates. At most once a day, while the app is open, it reads `latest.json` from the [releases of Crabaret](https://github.com/bee-zed/crabaret/releases). Nothing about the person or the phone is in that request beyond what every web request shows. It downloads only after a press, and only from that address. Before Android's installer opens, the app checks the size, the SHA-256, that it is this app, that it is newer, and that it is signed with the same key. Google Play Protect may ask a question of its own the first time.

## Building
Needs JDK 21, the Android SDK (platform 36) and Gradle 8.14.

```
ONLINE=1 ./build.sh     # the first time: downloads the libraries, about 30 MB
./build.sh              # afterwards, without internet
```

| Option | What it does |
| --- | --- |
| `-Pstore` | For the Play Store: without the update code and without the permission to install apps |
| `-Ptest` | A second app, "com.crabaret.app.test", that lives beside the real one. `-PtestCode`, `-PtestName`, `-PtestUpdates` (address of a `latest.json`), `-PtestDiscovery` (UDP port) and `-PtestPorts` (the ports of servers looked for on the phone itself, instead of 16192 and 8096) change it for tests. Never share this one: it accepts updates from the test address and can be looked into |

The list of parts is made from the libraries that are really in the app. The build stops when one is missing from `app/parts.json`, or is listed there and no longer used.

The signing key is read from `~/.local/share/crabaret-signing/signing.properties`, or the file named in `CRABARET_SIGNING`.

## Installing
```
adb devices
adb -s <name> install -r app/build/outputs/apk/release/app-release.apk
```

## Where things are
| File in `app/src/main/java/com/crabaret/app/` | What |
| --- | --- |
| `Server.kt` | Finding the server, signing in, requests, what an item is |
| `Pictures.kt` | Loading and keeping pictures |
| `Trim.kt` | What is deleted of what is kept |
| `Kept.kt`, `Store.kt` | Kept pages: when they are written and dropped; their files |
| `Snapshot.kt`, `Held.kt` | How a page is written down, and shown again |
| `Notice.kt` | The line that says a page could not be fetched again |
| `HomeData.kt` | What Home is made of: fetching and keeping it |
| `Blur.kt` | The blurred placeholder shown until a picture is there (BlurHash) |
| `Look.kt` | Colours for dark and light, text, icons, buttons, fields |
| `MainActivity.kt` | Navigation, connecting, signing in, making an account |
| `Servers.kt` | The lists of used and found servers |
| `Match.kt` | Whether app and server fit, and what kind of server it is |
| `Web.kt` | The server's web version inside the app |
| `About.kt` | Versions, the screen for versions that do not fit, notes, parts and licences |
| `../open/.../Updates.kt` | Looking for a newer app and installing it. `../store/.../Updates.kt` stands in its place for the Play Store |
| `Settings.kt` | All settings, and the talk with `/Crabaret/Settings` |
| `Tracks.kt` | Which sound and subtitles a film starts with |
| `Screens.kt` | Home, library, details, search, favourites |
| `Rows.kt` | Reading the rows a Crabaret server proposes for Home |
| `Seasons.kt` | The page of a season, and the rows of seasons and episodes |
| `Order.kt` | The order of a series, and which episode starts |
| `Actions.kt` | The Resume button, the watched icon, the three dots |
| `Marking.kt`, `Selection.kt` | Marking as watched; selecting several and Undo |
| `Identify.kt` | Finding the right film or series by hand |
| `Film.kt` | What plays: the player, the talk with the server about it, sleep timer, notification. It lives on without a screen |
| `PlayerActivity.kt` | The screen that shows it: controls, menus, gestures, small window |
| `Outside.kt` | Playing in another app |
| `FilmData.kt` | Reading the film's file: M2TS and MTS packets, the start of the file |
| `Sound.kt` | Noticing that a film's sound does not play |
| `Failure.kt` | What to say when the player gives up |
| `Profile.kt` | What this phone can play by itself |

The font is Inter (SIL Open Font License, `FONT-LICENSE`). The Apache License is in `LICENSE-APACHE-2`.
