# Live TV Home — an ad-free launcher for the NVIDIA Shield (2019)

A home screen built around live TV from your **HDHomeRun**, with **Plex** one press away in the Streaming row.
Your streaming apps (YouTube, Prime Video, Disney+, Plex) and your Plex movies sit right on the home screen too.
No ads. The app only talks to your HDHomeRun tuner, `api.hdhomerun.com` for guide data,
your Tunarr server and IPTV playlist / guide if you add them, Open-Meteo (and Zippopotam.us for a ZIP code) if you turn on weather, the Iowa Environmental Mesonet (NWS radar) and Esri map tiles when you open the radar, the National Weather Service for alerts, your Plex server and `plex.tv` for the one-time sign-in if you link Plex, your Jellyfin or Emby server if you add one, and GitHub to look for new releases (when the app opens, every few hours while it's open, and when you press **Check for updates**).

**Error reports:** crashes, error lines and the app's log lines are sent to the developer's [Sentry](https://sentry.io) project, so problems can be found and fixed. Tokens, passwords and keys are masked first, exactly as in the on-device log (⚙ Settings → Log). No screenshots or screen recordings are sent, and nothing that identifies you.

**Usage statistics:** to see which features are used, the app also counts each use of a feature (live TV by kind of source, the guide, recordings, Plex / Jellyfin / Emby playback, the sleep timer, cameras, weather and so on). Once a day it sends a summary with the app version, the device model, the layout and theme, and which kinds of source are set up (yes / no, or how many). Never channel names, titles, addresses, accounts, or which other apps you open. Installs are told apart by a random ID made for this alone. ⚙ Settings → System → **Share usage statistics** turns it off.

## The three layouts (switch any time in ⚙ Settings → Home screen layout)

| | Layout | What it is | Best for |
|---|---|---|---|
| **A** | **Guide** (default) | Streaming apps across the top. Below them, your channels on the left showing what's on now with a progress bar, and a preview of the selected channel on the right (show, time left, description, up next). | Channel surfers |
| **B** | **Channel Wall** | Big tiles across the top: Resume, Full Guide, Settings (plus Cameras if you've added any). Below them: your Streaming apps, Plex Continue watching and Recently added movies, a wall of channel cards showing what's on now, then all apps. | Everyday mixed use |
| **C** | **Simple** | A large clock and huge tiles: a double-width Watch TV, then TV Guide (opens the Full Guide grid) and Apps (plus Cameras if you've added any). Plex is still in the Streaming row. | The restricted profile: anyone can get to TV in one press |

## Look and feel

The design is inspired by Apple TV:
- **Background:** art from whatever is selected (the current show, or a Plex movie's backdrop) fills the screen behind the menus, dimmed. Full-size art is shown sharp; pictures too small for that become a soft blur of their colors.
- **Tiles:** frosted-glass tiles with no borders. Scrolling rows run to the screen edges.
- **Focus:** the selected item lifts, grows and gets a soft white glow that fades out around it. Text keeps its colors.
- **Streaming apps:** shown as their banners only, with no names underneath.

**Colors:** pick a look in ⚙ Settings → Home screen → **Colors**. It changes every screen at once.
- **Classic black:** near-black with grey glass (the original look).
- **Midnight blue:** deep blue-black with a soft blue glow and blue-tinted glass, like Google TV and Plex.
- **Colors from the show:** the background takes its color from the art of whatever is selected, so the screen changes mood as you move around.
- **Deep teal:** a dark blue-green slate with teal glass and accents.
- **Liquid Glass:** modeled on Apple TV's tvOS 26: clear glass tiles with thick, light-catching edges and rounded pill corners, and more of the selected show's art showing through, tinted from it.

Each profile keeps its own choice. The colors for each look are in `Ui.applyTheme()` if you want to tune them.

## Set up from your phone

Typing addresses with a remote is slow. Instead, go to ⚙ Settings → **Set up from your phone** and scan the QR code with your phone's camera. A settings page opens on your phone, where you can:
- find your **HDHomeRun** on the network and pick it, or type its address
- set the **Tunarr**, **IPTV playlist / guide** and **Plex server** addresses
- set the **weather** location
- **add or remove cameras** (passwords are masked)

Press **Save**, and the TV reloads its channels right away.

- Your phone must be on the same Wi-Fi as the TV. The page is served by the TV itself, on port 8765, and nothing goes over the internet.
- The page only works while the QR code is showing. It stops when you press Done, and on its own after 15 minutes.
- The QR code holds a random key that changes every time, so other devices on your network can't change settings. Settings PIN, if set, still guards the Settings screen where the code appears.
- If scanning doesn't work, type the address shown next to the code into the phone's browser.

## Phone remote

Use your phone as the remote: go to ⚙ Settings → Sources → **Phone remote** and scan the QR code. The page has the arrows and OK (hold OK for the menu), Back, Home, Guide, volume, channels, pause and rewind, CC, and a number pad. Choose **Add to Home Screen** in the phone's browser to keep it as an app with its own icon. (It isn't a full installable PWA: browsers require HTTPS for that, and the TV serves plain HTTP on your network.)

- Like the setup page, the TV serves it on your home network (port 8766; other Android profiles use a different one). It stays on after you close the QR code, until you choose **Turn off**.
- The link holds a random key that only presses buttons; it can't open the setup page. **New code** replaces it, so phones that had the old link stop working.
- If the TV's address changes, scan the code again. Reserving its address in your router avoids that.
- **In other apps** (Netflix, Plex…), Android doesn't let an app press keys. With the Home button service on in the TV's Accessibility settings, Home, Back and Sleep work there, and from Android 13 the arrows and OK too. It can't wake a sleeping TV.

## Security cameras (Eufy and other RTSP cameras)

Add cameras in ⚙ Settings → **Cameras** → **Add camera**: give each one a name and its stream address. Once you have at least one, a **Cameras** button appears on every layout.
- **Grid:** up to four cameras show live at once, muted. Press OK on one to open it full screen with sound. Left and Right switch cameras, and Back returns to the grid. With only one camera, it opens straight to full screen.
- **Reconnecting:** a dropped stream reconnects by itself every few seconds. The screen says why it dropped, for example "Can't reach this camera" or a wrong password.
- **Getting the address from Eufy:** in the Eufy Security app, open the camera → Settings → Storage (or NAS) → **RTSP stream**. Turn it on, set a user name and password, and copy the address it shows. It usually looks like `rtsp://user:password@192.168.1.50/live0`, but use exactly what the app shows.
- **Which Eufy cameras work:** RTSP is offered on many plugged-in models, such as the Indoor Cams, some SoloCams and floodlights, and cameras on a HomeBase 2 or 3, depending on firmware. Battery cameras usually don't stream around the clock, to save battery.
- **Battery cameras:** run [go2rtc](https://github.com/AlexxIT/go2rtc) with the eufy-security-ws add-on (for example in Home Assistant) and add go2rtc's RTSP address here, such as `rtsp://192.168.1.10:8554/front_door`.
- **Privacy:** camera addresses, including passwords, are stored only on this device. Passwords are masked in Settings and in the log.
- **Connection type:** the app tries RTP over TCP first and switches to UDP if the camera won't accept TCP. The log shows which one worked.
- **Eufy keyframe repair:** Eufy cameras send each keyframe in a form most players can't recognize, so the picture never starts and the spinner keeps going. Over TCP, the app sends the stream through a small built-in relay that rebuilds those keyframes in the standard form. Everything else passes through unchanged, and the log notes how many keyframes it repaired.
- **"Stream Not Found (404)" after it worked:** battery cameras behind a HomeBase stop serving RTSP after a while to save battery. Open the camera's live view in the Eufy app, or set it to continuous recording if your model supports it, and the stream comes back.
- **Passwords:** a camera password can't contain `@`, because the video player misreads the address. Settings warns you if it does. Other symbols are fine.
- **"The camera turned down the user name / password (401)":** the camera itself is rejecting the login, so it's not an app problem.
  - In the Eufy app, turn the camera's RTSP setting off and back on, re-enter the user name and password, save, and restart the camera.
  - To check outside the app, open the same address in VLC on a computer (Media → Open Network Stream).

## Updating the app

Updates install from inside the app, with no computer or `adb` needed. It works from the main profile or the restricted profile, and the update applies to every profile. On the Shield the restricted profile is allowed to install apps; if Android blocks installs in a profile, the app says so and you update from the main profile instead.

- **Automatically:** when the home screen opens (and again every 6 hours while it stays open), the app quietly asks GitHub for the newest release. If it's newer than what's installed, it downloads and installs it without asking. Android 11 (the Shield) still shows its own one-tap **Update** confirmation; newer Android versions install it silently. If you're watching TV when it finds one, it waits until you're back on the home screen. Nothing shows when you're up to date or offline.
- **From the TV:** ⚙ Settings → System → **Check for updates**. It asks this repo's GitHub Releases for the newest version, shows its notes, and on **Install** downloads the APK and hands it to Android, which asks you to confirm. The launcher then restarts on the new version with all settings kept.
- **From your phone:** download the APK to your phone, open ⚙ Settings → **Set up from your phone**, scan the code and use **Install an update** at the bottom of the page. Confirm on the TV. This needs no token.
- **Private repo:** give the app a GitHub token so it can read the Releases. Make a *fine-grained* token at github.com → Settings → Developer settings → Personal access tokens, with access to **only this repository** and **Contents: Read-only**. Paste it into **GitHub token** on the phone setup page. It's stored only on the TV and never shown again; **Remove token** on the same page removes it. A token is never built into the APK (anyone could read it out of a published file). The token is only sent to `api.github.com`, and the log masks it.
- **The first time,** Android asks you to let Live TV Home install apps. Settings walks you there (on the Shield: Device Preferences → Security & restrictions → Unknown sources → Live TV Home). This is a separate switch in each profile, so turn it on in every profile you'll update from.
- **Restricted profile:** anyone using it can install updates, but only genuine Live TV Home updates signed with your key. Set a Settings PIN if you want to control who can. After 3 wrong PINs, entry pauses (30 s, doubling each time).
- **Safety checks:** before installing, the app checks that the APK is Live TV Home, isn't older than what's installed, and is signed with the same key. If any check fails, it explains why and installs nothing.

**Publishing an update:**
1. Raise `versionCode` and `versionName` in `app/build.gradle`.
2. Build the APK on the **same computer** as the installed copy. Release builds are signed with that computer's debug key, and Android only accepts an update signed with the same key. APKs built by GitHub Actions use a different key every run, so they can't update an existing install.
3. Create a GitHub Release tagged `v<versionName>` (for example `v1.2`) and attach all four APKs: `LiveTVHome-64bit.apk` and `LiveTVHome-32bit.apk` from `outputs/apk/app/release/`, and the bridge's `app-arm64-v8a-release.apk` and `app-armeabi-v7a-release.apk` from `outputs/apk/bridge/release/`.

**The app ID changed** (December 2026) from `com.dave.livetvlauncher` to `com.livetvhome.launcher`. Android can only update an app to an APK with the same ID, so each release also carries a *bridge* build under the old ID, named the way older copies look for. A copy under the old ID updates to the bridge, which installs the app under the new ID next to it, hands over its settings (only to that app, signed with the same key), and from then on sends Home there. The new app then offers to remove the old copy. On a TV with a restricted profile, allow the new app in that profile (Allowed apps) **before** removing the old copy, or the profile is left without its home screen. The Home button helper (Accessibility) has to be turned on again for the new copy.

## Log

The launcher keeps a small log to help track down problems: channel loading, tuning and how long it took, playback errors, Tunarr, Plex and weather failures, cameras, and crashes.
- One file is kept per day, and only the last 3 days are kept. Each day's file stops at 1 MB, so it can't grow large.
- To read it on the TV, go to ⚙ Settings → **Log**.
- To copy it to a computer: `adb pull /sdcard/Android/data/com.livetvhome.launcher/files/logs`
- Plex tokens, HDHomeRun keys and camera passwords are masked before anything is written.

## Weather

Every layout can show the current weather next to the clock, for example ☁️ 57°. To turn it on, go to ⚙ Settings → **Weather** and enter a ZIP code or city.
- Data comes from [Open-Meteo](https://open-meteo.com), which is free and needs no account or key.
- It updates every 30 minutes.
- US locations use °F and most other places use °C.
- Weather is off until you set a location. What you type is looked up once: US ZIP codes at [Zippopotam.us](https://zippopotam.us) and place names at Open-Meteo. After that, only the location's coordinates are sent to Open-Meteo.
- Clear the field to turn weather off again.
- **Forecast and radar:** select the temperature next to the clock (OK on the remote, or tap it) to open the weather screen.
  - **Hourly** (opens first): the next 24 hours — temperature, conditions and chance of rain for each hour.
  - **10-day forecast:** highs, lows, conditions and chance of rain for each day.
  - **Radar:** the last hour of the National Weather Service NEXRAD radar mosaic (5-minute steps, looping) on a dark map centered on your location. Press **Down** to move into the map: the arrows move it, **OK** zooms in, **Rewind** or **Back** zooms out, and **Back** at the starting zoom returns to the tabs. US only.
  - Left / Right switch tabs; Back closes.
  - Radar comes from the NWS mosaic via the [Iowa Environmental Mesonet](https://mesonet.agron.iastate.edu) and the map from Esri. Both are downloaded only while the Radar tab is open.
- **Weather alerts (US):** the launcher checks the [National Weather Service](https://www.weather.gov) every 5 minutes for watches, warnings and advisories at your location.
  - **On the home screen:** a pop-up shows the alert, how serious it is, how long it lasts and the areas covered. **Dismiss** hides it for good. **Details** shows the full NWS text and what to do. **Later** (or Back) hides it until the app restarts.
  - **While watching TV:** a colored banner appears across the top for 15 seconds, without interrupting the show.
  - **Minor advisories** don't pop up; they only appear in the weather screen.
  - **⚠ next to the temperature** means an alert is active. Select it to see every alert at the top of the weather screen.
  - To turn alerts off, go to ⚙ Settings → **Weather alerts** → Off. Outside the US there are no alerts.

## Streaming apps and Plex movies

Every layout now has a **Streaming** row of big app banners. By default it shows YouTube, Prime Video, Disney+ and Plex (and SmartTube, if it's installed). It only shows the apps that are allowed in the current profile.
- **To add an app:** open **Apps**, hold OK on the app and choose **Add to Streaming row**.
- **To move or remove an app:** hold OK on it in the Streaming row and choose **Move** (then ◀ ▶, and OK when done) or **Remove**.
- **Plex rows:** *Continue watching* and *Recently added movies*, with posters. OK on something you've partly watched asks **Resume from 1:07:57** or **Start from the beginning** (Plex, Jellyfin and Emby).
- **Trending and Watchlist rows** (Plex): popular movies and shows from Plex Discover, and your Plex Watchlist. Titles already on your server say *In your library* and play straight away. Anything else opens a card with the summary and rating, and an **Add to Watchlist** / **Remove from Watchlist** button. Turn the rows off in Settings → Plex. They use Plex's online Discover service, which isn't a documented API, so they can stop showing if Plex changes it.
  - **Channel Wall** shows them right under Streaming.
  - **Guide** shows them below the channel list.
  - **Simple** shows Continue watching, then the Trending and Watchlist rows (not Recently added).

**Connect Plex:** ⚙ Settings → **Plex** → you'll get a 4-letter code. On your phone, go to `plex.tv/link` and enter it. The launcher then finds a server that account can use and picks the first address that answers: your own servers before shared ones, the home network before the internet, and Plex's secure address before plain http (so servers set to *Secure connections: Required*, servers in Docker, and servers shared with you all work). If the server's address changes later, it finds it again on its own. If linking fails, the reason shows on screen and in the log. Do this inside the restricted profile if that's where you want the rows, because each profile keeps its own settings. Sign in as the Plex Home user that profile should see.

**Opening a movie** (⚙ Settings → Plex → *Open Plex movies in*):
- **Built-in player** (default): plays the file directly from your server, with no transcoding, and resumes where you left off. It reports progress back to Plex, so Continue Watching and watched status stay correct. OK = pause, Left = back 10 s, Right = forward 30 s. If a file can't play here (usually audio the device can't decode), the screen says so and **OK opens it in the Plex app** instead.
  - **Frame rate:** movies and shows switch the TV to the video's own rate (23.976, 24, 25 … Hz) at the same resolution while they play, so film doesn't judder or shimmer from 3:2 pulldown at 60 Hz. The TV goes black for a moment while it switches. Turn it off in ⚙ Settings → Playback → **Match movie frame rate**. The rate comes from Plex / Jellyfin / Emby, and the TV switches before the video starts, so playback and the receiver's audio aren't interrupted. Only if the server doesn't know it does the player measure it from the first few seconds of video and switch then. A brief audio dropout while the TV switches doesn't hand the title to VLC. The log shows the video's frame rate and what the TV switched to.
  - **Dolby Vision profile 7** (UHD Blu-ray rips, `dvhe.07`) plays on the Shield's Dolby Vision decoder, which doesn't officially support it. There are two kinds: *MEL* discs (almost-empty enhancement layer) play fine in Dolby Vision; *FEL* discs (full enhancement layer) make bright areas flicker, because the Shield can't use the enhancement layer. With ⚙ Settings → Playback → **Dolby Vision profile 7** on **Automatic** (the default), the player checks each profile 7 title once, before it starts, by reading two short pieces of the file, then plays FEL discs as HDR10 and MEL discs as Dolby Vision. The result is remembered for that title. **Always Dolby Vision** / **Always HDR10** override it.
  - **Dolby Vision profile 7 on other devices** (Google TV / Chromecast, Fire TV, onn and other boxes whose Dolby Vision decoder only takes profile 8): the player converts profile 7 to profile 8.1 as it plays, frame by frame, the way Kodi and dovi_tool do. It drops the enhancement layer and rewrites the Dolby Vision metadata for a single layer, so the TV still gets Dolby Vision with its scene-by-scene brightness data. MEL and FEL discs both play this way, so no file check is needed. On FEL discs the base layer's mapping curves are turned off, because without the enhancement layer they would make bright areas wrong. **Always HDR10** plays the HDR10 base layer instead. If the device's decoder lists profile 7 itself, it gets the file unchanged. The log shows which happened, and after a few seconds how many frames were converted.
  - **Shield AI upscaling:** a Shield system setting that apps can't switch on themselves. ⚙ Settings → Playback → **Shield AI upscaling** opens the Shield's Display & Sound page, where it is. The built-in player and VLC both draw video in the way upscaling needs, and frame-rate switching keeps the TV at 4K. The Shield only upscales SDR video below 4K (720p / 1080p), so it doesn't apply to 4K or HDR / Dolby Vision titles.
  - **1080p TVs and TVs without HDR:** before playing, the player compares the video (size, codec, HDR) with the TV's highest resolution and HDR support and this device's decoders. It plays the original file whenever the device can decode it, so a 4K file on a 1080p TV is decoded at 4K and scaled down by the device, which looks better than a re-encoded copy. It asks Plex / Jellyfin / Emby for a converted version sized for the TV only when the device can't decode the video, or when the video is HDR and the TV has no HDR. The server then tone-maps it to SDR if tone mapping is on (Plex needs Plex Pass). The log shows which it chose and why.
  - **TVs without Dolby Vision:** the player checks what the TV supports when it opens. If the TV doesn't list Dolby Vision, profile 7 and 8 files play their HDR10 (or HLG) version instead. Profile 5 files have no HDR10 version and may show wrong colors on such a TV. The log shows what the TV supports.
- **Plex app**: the launcher opens the title in Plex with a "play" link. Plex releases 2026.18 and later often open without playing, a known Plex bug. So a few seconds later the launcher also asks the Plex app to play it through Plex's own remote control.
  - That second step needs remote control turned on in the Plex app: Settings → Advanced → **Advertise as player** (wording varies by version).
  - If Plex still only opens, the log says why. The built-in player avoids all of this.

**Jellyfin and Emby:** ⚙ Settings → Sources → **Jellyfin** or **Emby** → enter the server's address (the one you open in a browser, usually port 8096), then sign in:
- **Jellyfin Quick Connect** (if your server has it on): the TV shows a 6-digit code; in the Jellyfin app on your phone, open Settings → Quick Connect and enter it.
- **Username and password**, on the TV or from your phone (⚙ Settings → Sources → *Set up from your phone*). The password isn't stored, only the session the server gives back.

Their *Continue watching* (including the next episode of shows you're watching) and *Recently added movies* join the Plex rows on the home screen. Titles play in the built-in player, straight from the file (no transcoding), resume where you left off, and report progress back to the server.

**Prime Video, Disney+, Netflix and Hulu in Continue Watching:** ⚙ Settings → Sources → **Streaming apps** → *Show in Continue Watching*, and allow the permission. Titles you're partway through join the same row, by when you last watched them, and OK opens the title in its own app.
- These services have no public way to ask for your watch history. The launcher reads Android TV's own *Watch Next* list, which each app chooses whether to fill, so **what shows depends on the app and the TV**. The same page lists each service and how many titles it shares; *Shares nothing here* means the app put nothing there that other apps may read.
- Promotions, finished titles and anything not watched for 90 days are left out.
- If Android doesn't ask for the permission, allow it from a computer: `adb shell pm grant com.livetvhome.launcher android.permission.READ_TV_LISTINGS`
- The list is read on the device. Only the poster pictures are loaded from the internet.

**About ads inside apps:** the launcher itself has none. Ads *inside* YouTube, Prime Video, Disney+ or Plex's free channels depend on your subscription with each service, and no launcher can remove them.

## Watching TV

Pick a channel and it plays right away in the built-in player, straight from the tuner.

**Recent Channels:** every layout has a row of the last 10 channels you watched, newest first, each showing what's on now. In the Guide it sits above the channel list; on Channel Wall and Simple it's above Streaming.

**The Guide's preview box:** press Right from the channel list to select it. Up / Down scroll through the full show description, OK opens the channel, and Left goes back to it in the list.

**Live preview in the Guide:** when you rest on a channel in the Guide layout for about a second, its preview panel plays that channel live, without sound. The logo shows until the video starts. Channels the device can't decode use VLC, as in the full player. The preview uses one tuner while it plays and gives it back as soon as you open a channel, move to another row or leave the Guide. To turn it off, for example if your tuners are often all busy, go to ⚙ Settings → **Live preview in the guide**.

**Two channels at once (game days):** while watching, press Up / Down for the channel list, hold OK on another channel and choose **Watch side by side**.
- Both play at once: side by side, or press **OK** for picture in picture (one full screen, the other small in the corner). In picture in picture the big screen always has the sound: **Left / Right** swap the two channels, so the one you pick goes big (it takes a second or two while the tuners switch).
- Side by side, only one screen has sound: **Left / Right** choose which. It gets an outline and 🔊, and the channel list, number keys and CH ± change that screen.
- **Back** closes the other screen; the one with the sound goes full screen.
- Each antenna channel uses a tuner (an HDHomeRun with 2 tuners can show two at once). The second screen plays live, without pause / rewind.

**Live preview in the Full Guide:** the full-screen Full Guide (Guide button, or the Full Guide button on the home screen) always plays the selected channel, muted, in the top right corner, after about a second on a channel (its logo shows until the video starts). It follows the selection and gives the tuner back as soon as you watch something or leave the guide. (The setting above only affects the home screen.) The guide shown over live TV (Guide button while watching) has the same preview in its top right corner. It uses a second tuner, except for the channel you're watching, which shows its logo instead.

**Subtitles and closed captions:** turn them on in ⚙ Settings → Playback → **Subtitles / captions**, or while watching by **holding OK** (or a remote's CC button, or the **CC** touch button). The choice is remembered. If you turn them on and no captions turn up, the player tells you (on live TV, after about 15 seconds without any).
- Antenna channels show their broadcast closed captions.
- Plex movies show subtitles stored in the file, and separate subtitle files (.srt, .ass, .vtt) that sit next to the movie on your Plex server. The player picks your device's language first, then English.
- Text size and style follow Android's caption settings (Settings → Accessibility → Captions).

**Starting up:** when the app starts, for example after the Shield reboots or when you open it on a tablet, it goes straight to the last channel you were watching, like a cable box. Press Back for the home screen. It happens once per start, never on later Home presses. To change it, go to ⚙ Settings → **When the app opens** → *Show the home screen*.

| Remote | Action |
|---|---|
| Up / Down | Open the channel list (what's on each channel now). Up/Down to move, OK to switch, Back or Left/Right to close. It also closes by itself after 10 s. |
| CH+ / CH− | Next / previous channel directly |
| OK / ⏯ | Pause or resume live TV |
| Left / Right | Back 10 s / forward 10 s |
| ⏪ / ⏩ | Back 30 s / forward 30 s. Skipping past the live point takes you back to live. |
| Hold Left | Back to the channel you were just on |
| Info | Show or hide the info banner |
| Hold OK | Menu: subtitles / closed captions on or off, and the sleep timer. A remote's CC button switches subtitles directly. |
| 0–9 | Type a channel number (type `51` for 5.1) |
| Back | Return home. This releases the tuner and clears the pause buffer. |

**Sleep timer:** while watching, hold OK and choose **Sleep timer**: in 30 minutes, 1 hour, 90 minutes, 2 hours, or at the end of the show you're watching. A minute before, a message says so. When it runs out, the video stops and, if the Home button service is on (see *Home button*), the Shield goes to sleep, which turns the TV off too if the Shield is set to. Without the service, the video stops and the Shield sleeps on its own schedule. The timer keeps counting if you change channels or go to the home screen; hold OK › Sleep timer again to turn it off.

**On a tablet or phone (touch):**
- **Tap** the video to show or hide the controls: ← back, −30 / −10 / pause / +10 / +30, ☰ Channels, CH ▲▼, and **● LIVE** when you're behind live. The controls fade after 4 seconds unless paused.
- **Swipe up or down** to open the channel list. Tap a channel to switch, or tap outside the list to close it.
- **Swipe left or right** to go back or forward 30 s. **Double-tap** the left or right half to go back or forward 10 s.
- Plex movies get the same tap controls (−10 / pause / +30).
- None of this affects the TV remote.

**Any video or audio format:** the built-in player uses the device's own decoders when it can. If a channel or Plex file uses a format the device can't decode, the app switches to VLC's engine automatically, which has its own decoders. For example, phones and tablets like the OnePlus Pad usually can't decode the MPEG-2 video and AC-3 audio of antenna channels. Pause, rewind and the channel list work the same in VLC mode. Once a source has needed VLC, its other channels go straight to VLC. The log shows when VLC is used.

**Pause and rewind:** while you watch a channel, it's recorded to a buffer on the Shield's storage. The buffer holds up to 2 GB, about 15–20 minutes of an HD channel, and never more than a third of the free space. You can pause and rewind within it. The banner shows how far behind live you are. While paused, the channel keeps recording and holds its tuner. Changing channels or pressing Back clears the buffer.

You can change this in Settings → **Play channels with**:
- **Built-in player** (default)
- **Another video app** (VLC, Kodi, etc.)
- **HDHomeRun app.** That app has no "tune to channel" link, so it opens on its own guide.

**Favorites:** if you've marked favorite channels in the HDHomeRun app, set Settings → **Channels shown** → *Favorites only*.

**Tunarr channels:** if you run a [Tunarr](https://github.com/chrisbenincasa/tunarr) server, enter its address in ⚙ Settings → **Tunarr server**, for example `http://192.168.1.50:8000`.
- **Find Tunarr on the network** (in the Tunarr group, or on the phone page) searches for it and lets you pick it. It asks over SSDP first, then tries port 8000 on your network. If the saved address stops answering (say the router gave the server a new address), the launcher searches by itself, at most every 10 minutes, and switches to the server if it finds exactly one.
- Its channels are listed after your antenna channels, with guide data from Tunarr's own XMLTV guide.
- They play in the built-in player, with pause and rewind.
- *Favorites only* always keeps Tunarr channels.
- If a Tunarr channel has the same number as an antenna channel, the antenna channel wins.
- Typing a number on the remote picks an exact match first. For example, typing `4` opens Tunarr channel 4; type `41` for 4.1.

**IPTV channels:** in ⚙ Settings → Sources → **IPTV** → **Add IPTV source**, give it a name and enter your provider's M3U / M3U8 playlist link (easiest from your phone, see above). An Xtream-style `get.php?username=…&password=…&type=m3u_plus` link works too.
- **Restricted profile:** inside an Android restricted profile, IPTV sources can't be added and a source's playlist link can't be changed, on the TV or from the phone page. Sources already set up there keep working, and can still be removed.
- **More than one source:** add as many as you like (e.g. two providers, or a provider plus a free playlist). Each has its own name, playlist, guide and hidden groups; select one in Settings (or on the phone page) to rename it, change its links, choose its groups or remove it. Their channels follow each other in the channel list, numbered on from 1000 in source order. A setup from before this keeps its playlist as the first source.
- Channels are listed after the antenna and Tunarr channels. They keep the playlist's `tvg-chno` number when it's free; otherwise they're numbered from 1000 up, in playlist order.
- **Favorites:** hold OK on an IPTV channel (in the channel list or the Full Guide) and choose **Add to favorites**. Favorites get a ★ and move to the top of the IPTV channels. The list stays put while you're starring (so you can work down it), and re-sorts the next time you come back to it. Hold OK again to remove one.
- **Reminders:** the same hold-OK menu has **Remind me** for the channel's next show (in the channel list) or the show you're on (in the Full Guide), when the IPTV guide lists it. You get a pop-up a minute before it starts, as with antenna channels. Channels without a guide can't have reminders. They're remembered by channel name, so they survive playlist reloads.
- Guide: add an XMLTV link (plain or `.gz`) under **Guide (XMLTV)**, or leave it blank to use the guide the playlist names (`url-tvg`). Channels are matched by `tvg-id`, then by name. The guide is re-downloaded every 3 hours.
- **Channel groups** lets you hide playlist groups (`group-title`) you don't want. **Hide all** clears every box so you can tick just the few you want (it turns into **Show all** to undo). At most 3,000 channels are loaded, so hide groups to trim a big provider list.
- MPEG-TS streams get full pause and rewind. HLS (`.m3u8`), DASH, RTMP and RTSP streams play directly, and pause / rewind work within the stream's own live window. Formats the built-in player can't decode switch to VLC as usual.
- Playlist and guide links often contain your username and password. The TV shows only the host name, and the log masks them.

**Plex Live TV:** open Plex from the Streaming row. Plex doesn't allow other apps to open its Live TV screen or tune a channel directly, so you choose Live TV inside Plex. If your Plex DVR uses this same HDHomeRun, those channels are already in this launcher's guide.

## Recording (Live TV Home DVR, optional)

[Live TV Home DVR](https://github.com/davehess0/LiveTVHomeDVR) is a separate recording server that runs in Docker on a NAS. Without one, nothing here changes. With one linked:

- **Link it:** ⚙ Settings → Sources → **DVR server** → *Find the DVR on the network*, or enter its address. If the server has an API key, enter it there too.
- **Away from home:** set **Address away from home** to the DVR's `https://` address (set up on the NAS as in the DVR's [Watching away from home](https://github.com/davehess0/LiveTVHomeDVR#watching-away-from-home)). When the home address doesn't answer, the TV or phone uses that one by itself, and switches back at home. Away from home, antenna channels play as 720p H.264 (about 3 Mb/s, converted by the DVR) and IPTV channels come straight from the provider. Plex finds its own outside address once its **Remote Access** is on.
- **Live TV goes through the DVR.** The TVs and the recordings share the tuners, and a recording takes a tuner back from a TV if it has to. If the DVR doesn't answer, the launcher uses the HDHomeRun directly, as before.
- **Conflicts:** when more recordings overlap than the tuners can handle, the Recordings screen's **Scheduled** tab (the *All recordings* tile, or ⚙ Settings → DVR server → Recordings) marks the one that can't record with ⚠ and says what's using the tuners. Press OK on it and choose **Record … instead** to record a later airing of the same episode, when there is one.
- **Record from the Full Guide:** hold OK on a show for *Record this episode*, *Record new episodes* or *Record every episode I don't have*. Shows set to record have a ● in the guide. Hold OK again to cancel one (or stop one that's recording).
- **Scores:** once a game starts, the guide shows its score (*DAL 17 · SEA 21 · 4:12 - 3rd*, then *Final*): in the on-screen guide while watching, the info banner, the home screen and the Full Guide. The DVR looks them up (0.12 and later), and a game it's recording never shows its score. The banner leaves it out while you're behind live.
- **Skip commercials:** when the DVR has found the breaks in a recording, *Commercial · OK to skip* shows during each one, and OK jumps past it.
- **Recordings row** on all three home screens, kept short: what's recording now, then one tile per show with something you haven't watched (up to 12), most recent first. A show's tile is its next episode to watch and says how many more are waiting (*S04E409 · +4 more*). Watched recordings are left out; the *All recordings* tile at the end has everything. OK on a partly watched one offers *Resume* or *Start from the beginning*. Where you stopped is saved on the DVR, so another TV picks up from there.

## Build the APK

Pick one:
- **Android Studio:** File → Open → this folder → Build → Build APK(s). The APK lands in `app/build/outputs/apk/`.
- **GitHub Actions:** push this folder to a repo. `.github/workflows/build.yml` builds `LiveTVLauncher-apk` as a downloadable workflow artifact.
- **Command line** (with the Android SDK installed): `./gradlew assembleRelease`

Because VLC's engine is large, a build makes one APK per processor type instead of one that holds both:

- `LiveTVHome-64bit.apk` (64-bit, about 59 MB): **NVIDIA Shield, OnePlus Pad**, most phones and tablets, and the Android emulator (which translates ARM apps).
- `LiveTVHome-32bit.apk` (32-bit, about 45 MB): many TVs and streaming boxes run 32-bit Android even on a 64-bit chip, such as **Onn** boxes, **Chromecast with Google TV** and many **Sony** TVs. The 64-bit APK won't install on those ("App not installed").

Not sure which one? Try the 64-bit APK first, and if Android says *App not installed*, use the 32-bit one. Updates from inside the app pick the right one for you automatically, and the phone page's **Install an update** says so if you send the wrong one.

Ready-made APKs are attached to this repo's GitHub Releases.

**Building inside OneDrive (or Dropbox, etc.):** syncing locks Gradle's files mid-build. To avoid that, add a `buildRoot` line to `local.properties`, a per-computer file that isn't shared:
```
buildRoot=C\:/Users/<you>/AppData/Local/LiveTVLauncher/build
```
Builds then go there instead of `app/build/`, and the APK lands in `<buildRoot>/app/outputs/apk/release/`. Android Studio follows the same setting.

The release build is signed with the local debug key so you can sideload it without extra setup.

## Setting it as your home screen

The first time you open Live TV Home (on any device where it isn't already the home screen), it asks **"Make Live TV Home your home screen?"** Choose **Set as home** and Android shows its own "Home app" prompt; pick Live TV Home. Then the remote's Home button opens it and it starts when the device turns on. **Not now** asks again next launch; **Don't ask again** stops the prompt. You can do it again any time from ⚙ Settings → System → **Home screen app**.

- If Android's prompt has another launcher selected, select **Live TV Home** first: *Set as default* stays greyed out until you do.
- **NVIDIA Shield and Google TV:** these TVs have no screen for approving another home app, so Android refuses the request. Choose **Set up Home button** instead (offered when it's refused): it opens Accessibility settings, where you turn on **Live TV Home: Home button** (on the Shield: Settings → Device Preferences → Accessibility). From then on, whenever the TV's own home screen opens (the Home button, or backing out of an app), Live TV Home opens instead. It only notices the TV's home screen opening and doesn't read anything on screen. Turn it off there, or pick another home screen app in ⚙ Settings → System → Home screen app, to undo it. In a restricted profile, it has to be turned on in that profile.
- If it doesn't work, the app says why and what to do on that device. Some TV builds (Google TV, some Android TV) have no prompt, and the home screen can be set once from a computer with `adb shell cmd role add-role-holder android.app.role.HOME com.livetvhome.launcher`. Fire TV doesn't allow other home screens, and a restricted profile can't change it (use the main profile).

On a phone or tablet (OnePlus Pad, etc.) that's all you need. On the Shield's **restricted profile**, Android blocks changing the home app, so use the adb steps below instead (run from the main profile).

## Install on the Shield without loosening the restricted profile

Do these steps from the **main (owner) profile**. The restricted profile's PIN and restrictions stay as they are. The only change is allowing one more app in it.

1. **Turn on network debugging.** Settings → Device Preferences → About → click **Build** 7 times. Then Settings → Device Preferences → Developer options → turn on **Network debugging**. Note the IP address it shows.
2. **Install the app** from your computer:
   ```
   adb connect <shield-ip>:5555
   adb install -r LiveTVHome-64bit.apk
   ```
3. **Allow it in the restricted profile.** Settings → Device Preferences → Security & restrictions → Restricted profile → **Allowed apps** → turn on **Live TV Home**. Also check that **HDHomeRun** and **Plex** are allowed.
4. **Find the restricted profile's user ID:**
   ```
   adb shell pm list users
   ```
   Look for something like `UserInfo{10:Restricted profile:...}`. The `10` is the ID; yours may differ.
5. **Test it before making it the home screen.** Enter the restricted profile and open *Live TV Home* from the app list. Confirm your channels show up.
6. **Make it the home screen for the restricted profile only.** On current Shield software, `set-home-activity` reports success but does nothing. Disabling the stock launcher for that one user is what actually works:
   ```
   adb shell pm disable-user --user 10 com.google.android.tvlauncher
   ```
   Press Home. Live TV Home is now that profile's home screen, and the stock launcher's sponsored rows are gone there. Your main profile is untouched.
   (Optional: to get rid of the stock home screen's ads in your main profile too, run the same command with `--user 0`.)
7. **Check it:**
   ```
   adb shell cmd package resolve-activity --user 10 -a android.intent.action.MAIN -c android.intent.category.HOME
   ```
   You should see `com.livetvhome.launcher`.

### Getting out / undoing
- **Exit the restricted profile:** inside the profile, open ⚙ Settings → *Android settings* → Device Preferences → Security & restrictions → **Exit restricted profile** (it asks for your PIN). Confirm this menu is there **before** step 6. It used to be reachable from the stock home screen.
- **Emergency exit from a computer:** `adb shell am switch-user 0`
- **Bring back the stock home screen:** `adb shell pm enable --user 10 com.google.android.tvlauncher`
- **After a Shield system update**, the stock launcher can come back. Re-run step 6 if it does.

### Optional: lock the launcher's own settings
⚙ Settings → **Settings PIN** keeps people in the restricted profile from changing the layout or player. It's separate from your restricted-profile PIN.

## Troubleshooting
- **Automatic rechecks:** while the home screen is showing, the launcher reloads channels and the guide every 15 minutes.
  - If the HDHomeRun, Tunarr or IPTV playlist can't be reached, it tries again after 30 seconds, then 1 minute, then 2, then every 5 minutes until it's back. You don't need to do anything.
  - While a source is down, its last known channels stay in the list.
  - If the saved HDHomeRun address stops answering (for example, your router gave the tuner a new address), the launcher looks for the tuner on your network automatically.
- **Finding your tuner:** go to ⚙ Settings → HDHomeRun → **Find HDHomeRun on the network**. It searches your network, the same way HDHomeRun's own apps do, and lists every tuner it finds with its name, model, address and tuner count. Pick one to use it, or choose *Automatic*. The phone setup page has the same **Find HDHomeRun** button.
- **"Can't reach HDHomeRun"**: if it doesn't clear up on its own, set the tuner's IP in ⚙ Settings → HDHomeRun → HDHomeRun address. You can find it at `my.hdhomerun.com` or in your router. Reserving that address for the tuner in your router keeps it from changing.
- **"no guide data"**: the guide needs *Sync with guide server* enabled on the tuner, which it is by default. Channels still play without a guide.
- **A channel won't play**: all tuners may be busy with other TVs or recordings. Copy-protected cable channels are hidden automatically.

## Project layout
```
app/src/main/java/com/livetvhome/launcher/
  LauncherActivity   HOME screen host; swaps layouts
  GuideLayout        Layout A
  WallLayout         Layout B
  SimpleLayout       Layout C
  PlayerActivity     Built-in live TV player (Media3/ExoPlayer) + channel list overlay
  VlcEngine          VLC fallback for formats the device cannot decode
  Timeshift          On-disk pause/rewind buffer for live TV
  HdhrClient         Tuner discovery, lineup.json, guide API
  TunarrClient       Tunarr lineup.json + XMLTV guide
  IptvClient         IPTV M3U playlist + XMLTV guide (streamed, .gz ok)
  Weather            Current conditions for the clock (Open-Meteo)
  WeatherActivity    Hourly + 10-day forecast + radar loop with pan / zoom (NWS radar via IEM, Esri map)
  PhoneSetupServer   "Set up from your phone" web page + QR code
  RemoteServer / RemoteKeys  "Phone remote" web page (res/raw/remote.html) and pressing its buttons
  CamerasActivity    RTSP security-camera grid / full screen
  AppLog / App       Daily log files (3 days, 1 MB/day) + crash logging
  PlexClient         plex.tv link sign-in, server discovery, On Deck / Recently Added, progress reporting
  PlexStore          Plex cache + how to open an item (deep link or built-in player)
  ChannelStore       Cache + background refresh (every 15 min)
  Apps               Launching apps, app list, playback routing
  Updater / UpdateReceiver  In-app updates: GitHub Releases check, APK checks, Android installer
  SettingsActivity / AppsActivity / Prefs / Ui / ImageLoader
```
