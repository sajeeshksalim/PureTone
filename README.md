# PureTone — lossless music player with Android Auto + 10-band EQ

Made for: Samsung Galaxy S26 Ultra + 2026 GMC Acadia AT4 (Android Auto, wired or wireless).

## What it does
- **Car Sound** (fourth tab, merged from Equalizer GMC): sound profiles for every music app in the car,
  including Spotify, YouTube Music and Apple Music — Luxury (CLA Style), World Class (after Burmester, B&W, Mark Levinson,
  B&O, Meridian, Naim, McIntosh, Revel, Sonus faber), BE 6 inspired, Reference, Music and Driving
  families, ten bands, Richness and Streaming Enhance. Turns on by itself when Android Auto connects.
  Left/right balance, Auto Tune with the phone microphone, Speaker check, Subwoofer finder, car sound check,
  and app themes for all of PureTone. PureTone's own songs use the Car Sound profile in the car, or keep
  PureTone's equalizer (Car Sound, Options). Nothing recorded is stored.
- **Drive Mode** (Car Sound, Sound): the sound follows the drive in every music app Car Sound shapes, including
  Spotify, YouTube Music and Apple Music. Fuller bass and clearer vocals on the highway, relaxed in slow traffic, softer at
  night, a little brighter after two hours. Changes glide over about 25 seconds and a red light doesn't count as
  traffic. Speed comes from the phone's GPS, only while the car is connected, and is never stored. **Try a drive**
  plays the changes at home on any song. Turn off the car's own speed-based volume so the two don't add up.
- **Apple Music**: in its Settings turn **Crossfade on** and **Dolby Atmos off**, because it doesn't tell equalizers
  about every song. If songs are still missed, use the one-time computer step in Car Sound, Options.
- Plays **FLAC, WAV, ALAC, AIFF** (and MP3 / M4A / OGG) from your phone storage or SD card
- **Android Auto**: browse All songs · Lossless only · Albums · Artists · Folders on the car screen
- **EQ OFF = pure mode**: audio is passed through byte-for-byte, nothing added or removed
- **EQ ON**: 10-band equalizer (31 Hz – 16 kHz, ±12 dB) with 64-bit filters and automatic
  headroom so boosts never distort
- Presets: Flat, Car Clarity, Bass Boost, Treble Boost, V-Shape, Vocal, Rock, Pop, Classical, Arabic / Indian
- Two EQ buttons on the Android Auto player screen: **EQ on/off** and **Next preset**
- Shows the real file quality on the phone, e.g. `FLAC · 24-bit · 96 kHz`
- **Look & layout**: dark streaming-app style (black, flat dark cards, green accent). Tabs: **Home**
  (greeting, quick-pick albums, Recently added, Your top artists, Shuffle all; Equalizer and Dua
  settings at the top right), **Search** (search bar + Browse all), **Your Library** (chips:
  Songs, Lossless, Albums, Artists, Folders). Mini player above the tabs; full-screen player with a
  background tinted from the album art
- **Lossless only** (on by default, switch under the Library tabs): only FLAC, WAV, AIFF and ALAC
  are shown everywhere, including Android Auto. ALAC inside .m4a is detected from the file's codec.
  The built-in dua and welcome sounds are not affected
- **Search** (🔍 on the Library screen): songs, artists and albums as you type; tap a result to
  play through all matches. Android Auto search and "Play … on PureTone" voice search also work
- Gapless playback, shuffle, repeat, resume where you left off, voice "Play … on PureTone"
- **Car welcome dua**: when Android Auto connects, plays the full travel dua (*Allahu akbar… Subhanalladhi sakhkhara lana hadha…*)
  through the car speakers (your own recitation file, or the phone's Arabic voice)

## Get the APK — option 1: GitHub (free, no Android Studio)
1. On github.com, create a new **private** repository, e.g. `PureTone`.
2. Click **Add file → Upload files**, drag in **everything inside this folder**
   (including the hidden `.github` folder — on a PC, unzip first and upload the contents), then **Commit**.
   Tip: if the web uploader skips `.github`, create the file
   `.github/workflows/build-apk.yml` manually with **Add file → Create new file** and paste its contents.
3. Open the **Actions** tab. The "Build PureTone APK" job starts by itself (about 5–8 minutes).
4. When it shows a green tick, open the run and download **PureTone-APK** at the bottom.
   It's a zip containing `PureTone.apk`.

## Get the APK — option 2: Android Studio
Open this folder in Android Studio → **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
The APK is in `app/build/outputs/apk/`.

## Install on the S26 Ultra
1. Copy `PureTone.apk` to the phone and tap it.
2. Allow **Install unknown apps** for your Files app / browser when asked.
3. Open PureTone and tap **Allow** for music access and notifications.

## Make it appear in Android Auto (one-time)
Android Auto hides apps that were not installed from the Play Store, so:
1. Phone **Settings → Connected devices → Android Auto**.
2. Scroll down and tap **Version** about 10 times → confirm to turn on developer settings.
3. Tap the **⋮** menu (top right) → **Developer settings** → turn on **Unknown sources**.
4. Back in Android Auto settings → **Customise launcher** → make sure **PureTone** is ticked.
5. Connect to the car — PureTone appears with your other media apps.

## Car welcome dua (one-time setup)
1. Open PureTone → **Car** tab → turn on the switch, tap **Allow** for *Nearby devices*, then
   **Your car → Choose** and pick the Acadia. The welcome then works **only in that car** — never in
   any other car, even with Android Auto.
2. Tap **Allow** next to *Battery: Unrestricted* (needed so PureTone can wake up by itself).
3. Sound: the **Airline recording** (Saudi airline travel dua, built in) plays by default.
   You can also pick **Phone voice** (Arabic text-to-speech, airline style) or **Choose a file…**.
   **Volume** (default 80%): the media volume is set to this level while the dua plays, then restored.
4. **Test** section: *Play on phone* (hear it now), *Test in car now* (plays through the car
   speakers while Android Auto is on), *Play at next car start* (resets the 5-hour timer so the
   next start-up plays it by itself). *What happened* shows each step from your last drives.
5. In the car it plays about 3 seconds after Android Auto opens,
   on the first drive of the day (until 5:29 PM) and the first drive after 5:30 PM; other trips stay quiet.

## Best quality checklist
- Use FLAC / WAV files (16-bit / 44.1 kHz CD quality is all a car can use).
- Phone: Settings → Sounds and vibration → Sound quality and effects → **Dolby Atmos off, Equalizer off, Adapt Sound off**.
- Phone media volume at **maximum**, control loudness with the car's knob.
- Use only one EQ at a time: if PureTone EQ is ON, set the car's Bass / Mid / Treble to 0.
  For the absolute purest sound: PureTone EQ OFF and car tone controls at 0.

## Updating later
The app is signed with the fixed key in `app/puretone.keystore`, so new versions install
over the old one without losing settings. Keep the repository private.
