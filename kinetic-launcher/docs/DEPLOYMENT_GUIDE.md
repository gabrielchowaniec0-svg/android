# Kinetic Launcher — Build & Deploy Guide (Galaxy S25 Ultra)

> **Looking for how to use Kinetic?** Read [USER_MANUAL.md](USER_MANUAL.md): it
> covers everything in one organised place. This file is the build guide plus a
> running log of every change, in the order they were made.

This guide takes the Phase 1 code (AGSL fluid wallpaper, cinematic unlock
transition, launcher grid, customization/private-space manager) into a running
build on an S25 Ultra, over USB and over Wi‑Fi.

> Requirements: Android Studio Ladybug (or newer), JDK 17, Kotlin 2.0+ with the
> Compose compiler plugin, a device on **Android 13+** (AGSL needs API 33).
> The S25 Ultra ships well above that, so you're covered.

---

## 1. Project layout

`kinetic-launcher/` is a complete multi-module Gradle project:

```
kinetic-launcher/
├── settings.gradle.kts         includes all five modules
├── build.gradle.kts            plugin versions (apply false)
├── gradle/libs.versions.toml   version catalog
├── gradlew / gradle/wrapper/   Gradle 8.14.3 wrapper
├── app/                        com.android.application  <- the runnable module
│   └── MainActivity            MAIN/LAUNCHER + HOME; wires the modules below
├── launcher-core/              library: LauncherGrid + GridGeometry
├── wallpaper-engine/           library: FluidWallpaperService (+ its manifest entry)
├── lockscreen-transition/      library: CinematicUnlock + BiometricUnlockBridge
└── security-engine/            library: StealthCustomizationManager
```

Library manifests (e.g. the wallpaper service) merge into `:app` automatically.

---

## 2. Open and build

1. In Android Studio choose **File ▸ Open** and select the **`kinetic-launcher`
   folder itself** (the one containing `settings.gradle.kts`) — not the repo
   root above it, or Studio won't find any modules.
2. Let Gradle sync. Studio may offer to install SDK Platform 35 — accept.
   If it suggests an AGP upgrade, that's optional.
3. The run-configuration dropdown should now show **app**. Pick your phone
   and press **Run**. From a terminal the equivalent is:
   ```
   ./gradlew :app:installDebug
   ```

---

## 3. Put the S25 Ultra into developer mode

1. **Settings ▸ About phone ▸ Software information.**
2. Tap **Build number** seven times; enter your PIN when asked.
3. Back out to **Settings ▸ Developer options** (newly visible).

---

## 4A. Deploy over USB

1. In **Developer options**, enable **USB debugging**.
2. Connect the phone with a data‑capable USB‑C cable.
3. On the phone, approve **Allow USB debugging** for this computer (tick
   "Always allow").
4. Confirm the device is seen:
   ```
   adb devices
   ```
   You should see your serial listed as `device` (not `unauthorized`).
5. In Android Studio, pick the device in the target dropdown and press **Run**
   (`Shift‑F10`), or from a terminal:
   ```
   ./gradlew :app:installDebug
   ```

---

## 4B. Deploy over Wi‑Fi (wireless debugging)

Phone and computer must be on the **same network**. For Android 13+:

1. In **Developer options**, enable **Wireless debugging**.
2. Tap **Wireless debugging ▸ Pair device with pairing code**. Note the
   `IP:PORT` and the 6‑digit code shown.
3. On the computer, pair once:
   ```
   adb pair 192.168.1.42:37115
   ```
   Enter the pairing code when prompted.
4. Then connect to the (different) debug port listed on the main Wireless
   debugging screen:
   ```
   adb connect 192.168.1.42:39021
   ```
5. `adb devices` should now show the `IP:PORT` as `device`. Run from Android
   Studio as usual — the wireless target appears in the dropdown.

> Tip: after the first USB pairing you can switch to wireless without the cable
> using `adb tcpip 5555` then `adb connect <phone-ip>:5555`.

---

## 5. Activate the pieces on the phone

**Default launcher**
1. **Settings ▸ Apps ▸ Choose default apps ▸ Home app** (wording varies on
   One UI) ▸ select **Kinetic**.
2. Press Home. To go back to One UI Home while developing, repeat and pick
   Samsung's launcher.

**Using the home screen**
- Your real installed apps and icons are loaded automatically. On first run,
  your default phone, messages, browser, camera and gallery apps go along the
  bottom row.
- **Swipe left/right** to move between home pages. All swipes respond to a quick
  flick as well as a longer drag (`flingVelocityPx` / `swipeThresholdPx` in `HomeScreen.kt`).
- **Swipe up anywhere** to open all apps, One UI–style: it follows your finger,
  the wallpaper softens behind it, apps are in 4‑column pages you swipe
  sideways, and **Search** is the pill at the bottom. Swipe down to close.
  Long‑press an app for: Add to home screen, folders, Rename, Hide, App info.
- **⋮ menu** (top right of the app list): show hidden apps, **Sort A–Z**, and
  **Import layout from One UI Home**.
- **Swipe down anywhere** to pull down the normal Android notification shade.
- Icons are **frozen**. To edit, **press and hold empty wallpaper for about a
  second** (`EDIT_HOLD_MS` in `HomeScreen.kt`). In edit mode:
  - drag icons, folders and widgets to move them (they snap to half‑cells)
  - tap an item for options: remove, make or add to a folder, move to
    another page, resize (widgets)
  - the bottom bar has **Add apps**, **Widgets**, **Wallpaper**, **+ Page**,
    **Delete page** (empty pages only) and **Done**. Back also exits.
- The first time you add a widget, Android asks you to allow Kinetic to create
  widgets. Tap **Allow**, and tick "always" if offered.

**Your phone's layout (built in)**
- One UI Home doesn't let other apps read its layout, so Kinetic has your S25
  Ultra layout written into `app/.../MyPhoneLayout.kt`, copied from your
  screenshots. On first run after updating, Kinetic sets it up automatically:
  - home page: weather & clock widget at the top, Device care widget, the
    large 2 × 2 Google folder (tap its icons directly), Chowaniec, the Google
    search bar, and the Phone / Messages / Gmail / Camera dock
  - app list: your three pages in your order, with your Google, Microsoft,
    Samsung, Xfinity, games, food, streaming, creative, Amazon, smart‑home and
    "business" folders; anything else goes at the end, like new apps in One UI
- Kinetic adds the three widgets one by one. Android may ask you to allow
  Kinetic to add widgets; tap **Allow** (and "always" if offered).
- Your phone's home screen and app list use the same grid: 14 dp side margins,
  4 equal columns and 6 rows per app‑list page, so icons line up between the two.
- To start over: app list ▸ **⋮** ▸ **Reset to my phone's layout**.
- In edit mode, tap a folder ▸ **Make large (2 × 2)** / **Make small**.

**Look & motion**
- Every app icon is drawn into the same One UI–style squircle at the same size,
  including old square or logo‑only icons, so the grid looks even.
- Icons, folders and widgets have a soft 3D look: shadow, top gloss and a
  bevelled rim. Widgets get rounded corners.
- Tilt the phone: the home screen leans slightly and the wallpaper's ribbon
  layers shift at different depths (parallax). The sensor only runs while the
  home screen is visible.
- Icons squish when pressed, pages shrink/fade as you swipe, and app-list rows
  rise into place one after another when it opens.

**Opening apps, rings, menus and search**
- Apps **zoom open out of the icon** you tapped. Android doesn't let a
  third‑party launcher animate an app back *into* its icon when it closes, so
  instead the icon gives a little **landing bounce** when you come home.
- **Notification rings**: a thin ring in the wallpaper's blues spins around any
  app (or folder) with notifications. Turn it on once: Kinetic asks on first
  launch, or use app list ▸ **⋮** ▸ **Notification rings…** ▸ switch **Kinetic** on
  under **Notification access**. Kinetic only checks *which* apps have
  notifications; it doesn't read or store their contents.
- **Long‑press an app** for a One UI‑style pop‑up above the icon. It shows the
  app's own shortcuts (e.g. "New message"), plus **App info**, **Edit home**,
  **Remove** / **Add to home** / **More…**. App shortcuts only appear while
  Kinetic is the default Home app — that's an Android rule.
- **Folders** grow out of the folder you tapped and shrink back into it; the apps
  inside pop in one after another. Back or tapping outside closes it.
- **Smart search** (Search pill in the app list) finds: apps (best match first —
  press Enter on the keyboard to open it), quick maths (`15% of 80`, `12*(3+4)`,
  `2^10`, `sqrt 2` — tap to copy), Chowaniec pages, contacts (Kinetic asks for
  contacts access the first time; you can say no), Settings pages (Wi‑Fi,
  Bluetooth, Battery, Display…), **Search Chowaniec for …** and **Search the web
  for …**.

**Edit‑mode juice**
- Drag an icon onto another icon's spot: that icon **slides out of the way** into
  the spot you came from. Let go and they swap.
- Hold an app over the **middle** of another app for about half a second: the
  target swells and glows. Let go to **make a folder** (or drop it into an
  existing folder the same way).
- Widgets get a round **stretch handle** at the bottom‑right. Drag it and the
  widget stretches live; let go and it snaps to whole cells with a springy
  settle ("Not enough room" if something's in the way).

**Chowaniec integration**
- Kinetic recognises your **Chowaniec** app (the CH icon Chrome installed from
  chowaniec.net) by its name.
- **Long‑press Chowaniec**: shows Group Chat, Messages, Chowaniec AI, Notes and
  Settings. These come from the site's own app shortcuts when Chrome published
  them, otherwise Kinetic adds them itself.
- **Notification rings** work for Chowaniec's push notifications too.
- **Search**: type a page name (`notes`, `calendar`, `watch`, `games`…) or just
  `chow` to jump straight into that page inside the Chowaniec app, or use
  **Search Chowaniec for …** (opens chowaniec.net/search).

**Dynamic Island**
- A pure‑black, iPhone‑style island sits around the front camera, above every
  app, the status bar and the notification shade.
- Turn it on: app list ▸ **⋮** ▸ **Dynamic Island…** ▸ **Turn on in Settings**,
  then switch on **Kinetic Dynamic Island** and allow it. (Android only lets
  accessibility services draw above the status bar; it doesn't read the screen.)
  If the switch is greyed out, go to Settings ▸ Apps ▸ Kinetic ▸ ⋮ ▸ **Allow
  restricted settings** first.
- Music and calls need **Notification access** too (the same switch as the
  notification rings).
- What it shows, like iOS:
  - **Music/video:** album art on the left, a waveform tinted from the art on
    the right. Tap to open the app; hold to expand with title, progress (tap the
    bar to seek), and previous / play‑pause / next.
  - **Calls:** green phone and timer; incoming calls expand with the caller and
    the call's own Answer / Decline buttons.
  - **Charging** (with %), and **Silent / Vibrate / Ring** when you change the
    ringer.
- **Pull down** on it and it morphs open, following your finger the whole way;
  let go past about a third (or flick) and it finishes opening, otherwise it
  settles back. **Push up** on a big one to fold it the same way.
- Nothing is ever drawn over the camera: compact layouts keep the middle empty,
  and big shapes start their content below the camera.
- Like iOS, a song doesn't show while you're inside the app playing it. If it's
  paused and you've been out of that app for 10 seconds, the island shrinks to
  just the app's little logo (`MINIMAL_AFTER_MS` in `IslandModel.kt`); tap the
  logo to go back, or pull it down for controls.
- The gap above the island is set by `TOP_NUDGE_DP` in `DynamicIslandService.kt`.
- Tap outside to fold it back; it also folds itself after a few seconds. It
  hides in landscape. While resting it lets touches through, so pulling down the
  shade from the middle still works.

**More in the Dynamic Island**
- The pill is now slimmer: its top stays where it was, and its height is set so
  it's centred exactly on the camera. Change the gap in Settings ▸ Dynamic
  Island ▸ *Gap above the island* (the pill gets slimmer as the gap grows).
- **Timers / stopwatch** (Clock app): an orange timer icon and the countdown.
  Hold or pull down for Pause/Resume and Cancel. **Alarms** ring in the island
  with an orange *Snooze* and a grey *Stop*.
- **Directions** (Google Maps / Waze): the next turn arrow and distance; expand
  for the street and arrival time.
- **Chowaniec messages** drop down from the island with the sender and message.
  Tap to open, flick up to dismiss, or tap **Reply** to type an answer right there
  (when the notification offers a reply). Other messaging apps can do the same
  (Settings ▸ *Messages from all apps*).
- **Two things at once**: the second activity (e.g. a timer while music plays)
  pops out of the pill as a little bubble on the right; tap it to open that app.
- **Lock animation**: a padlock on the lock screen that swings open when you
  unlock.

**Smart stacks**
- In edit mode, tap a widget ▸ **Add widget to stack…** and pick another widget:
  both now share that spot. Swipe up/down on it to flip (it loops; dots show
  where you are).
- **Smart rotate** (on by default, per stack in the same menu) flips to what fits:
  the playing app's widget while music plays, calendar/weather in the morning,
  notes/reminders in the day, weather/battery in the evening. It leaves it alone
  for 3 minutes after you flip it yourself.
- The same menu can remove one widget from the stack or the whole stack.

**Wallpaper reactions** (each can be turned off in Settings)
- Unlock ripple from the middle, a ripple from any app icon you open, a soft
  pulse from the top for notifications, a green wave from the bottom when you
  plug in, and ribbons tinted with the album colours while music plays.
- Below 20% battery (or in Battery Saver) the wallpaper slows down and dims.
- **Apps react too:** home icons hop as each ripple passes them.

**Settings**
- App list ▸ **⋮** ▸ **Kinetic settings**, or **Settings** on the edit-mode bar.
- Setup status (default Home, Notification access, Dynamic Island) with shortcuts,
  every island feature, notification rings, haptics, icon size, and every
  wallpaper reaction.
- The **Haptics** switch now covers every buzz in Kinetic: home screen, island,
  Vault, secure camera and the plane spotter.

**Lock screen + live wallpaper**
- Kinetic uses the phone's normal lock screen. When you unlock straight to the
  home screen, the icons glide in along the wallpaper's flow lines.
- To set the wallpaper, enter edit mode and tap **Wallpaper**, then tap **Set
  wallpaper**. If One UI asks where to apply it, choose **Home and lock
  screens** so it animates on the lock screen too.
- If One UI only offers the home screen, Samsung is keeping the lock screen for
  its own wallpapers on that software version. A third‑party app can't override
  that setting.

---

## 6. Performance checks on the S25 Ultra

- Confirm the wallpaper actually runs at the panel rate: **Developer options ▸
  Show refresh rate** overlay, or profile with:
  ```
  adb shell dumpsys gfxinfo com.kinetic.launcher framestats
  ```
- The render loop is Choreographer‑driven, so it already matches the display's
  current refresh (60/120Hz depending on One UI's motion‑smoothness setting).
  If you see thermal throttling, drop the fbm octaves in the shader from 5 to 4
  and halve the grain term.
- Watch for jank during the unlock: the `Modifier.blur` in Phase A is the most
  expensive effect; lower `maxBlur` if needed.

---

## 7. What's deliberately left to you

- An icon‑pack renderer that turns `iconKey` into a themed drawable (icons
  currently come straight from the system, including One UI theming).
- A settings screen (grid size, edit hold time, unlock flow direction).
- Dragging items between pages (use "Move to next/previous page" for now) and
  drag‑onto‑icon to create folders (use the edit menu for now).


## Wallpaper studio

Edit mode ▸ **Wallpaper**, or Settings ▸ Personalise ▸ **Wallpaper**.
- **Styles:** smooth (*Ribbons, Waves, Silk*), abstract (*Aurora, Orbs*) and rough
  (*Crystal, Dunes, Static*). Each style has its own ripple. Waves send a swell
  rolling up and down. Silk gets fine folds. Aurora shimmers. Orbs push out a gooey
  bubble. Crystal shards flash in turn. Dunes get a gritty shock wave. Static tears
  into glitchy rows. Every style still reacts to unlocks, app launches,
  notifications, charging, music and tilt.
- **Colours:** 8 palettes, or the *Custom colour* slider to build your own.
- **Feel:** speed, brightness, grain and detail sliders.
- The big preview is the real shader. Tap it to see a ripple. Changes apply live.
  If Kinetic isn't your wallpaper yet, use **Set as wallpaper**.

## Focus

Open it from the app list ▸ ⋮ ▸ **Focus…**, Settings ▸ Personalise ▸ **Focus**, or
the **Focus** quick-settings tile. To add the tile, pull down the quick panel,
tap ✎ and drag *Focus* in.
- The tile turns your last Focus on or off. Long-pressing it opens the picker.
- Built in: Do Not Disturb, Sleep, School, Gaming, Personal and Driving.
- Hold a Focus to customise it:
  - Silence (Do Not Disturb)
  - Let every app through
  - Wallpaper dimming
  - Which home page to jump to
  - Which apps may still show rings and island pop-ups
- The island shows "*Sleep* On" when a Focus switches, and keeps its little icon
  next to the camera while it's on.
- For silencing, Kinetic needs **Do Not Disturb access** once. The picker
  has a link to it.

## Kinetic Commands

Type a command into the app-list search. A card shows what will happen; tap the
button or press Enter.
- **Call:** `call Mom`, `call 555 1234`. The first time, Kinetic asks to place
  calls directly. If you say no, the dialer opens ready to go.
- **Text:** `text Dad on my way`, `text Mom Smith: running late`.
- **Email:** `email Sam`.
- **Directions:** `route to O'Hare` (also `directions to`, `navigate to`, `take me to`).
- **Timers and alarms:** `timer 10 min`, `25 min timer`, `alarm 6:30am`, `wake me up at 7`.
- **Music and video:** `play lofi beats`, `youtube landing tutorials`.
- **Phone controls:** `flashlight on`, `wifi`, `volume`.

Kinetic sends each command to the app you use most for that job (Maps or Waze,
Spotify or YouTube Music…). This needs **Usage access**, which you can turn on
in Settings ▸ Setup. Without it, Android's default app is used.

## Focus schedules

Hold a Focus ▸ **Schedule** ▸ *Turn on automatically*. Pick the start and end
times and the days; overnight schedules like 10:30 PM–7:00 AM work.
**Driving** can also turn on when your car's Bluetooth connects. Kinetic asks for
Bluetooth permission the first time.

## More island activities

- **Deliveries and rides** (Uber, Uber Eats, DoorDash, Lyft, Grubhub, Instacart and
  others): the app's icon plus the ETA in green. Expanded, it shows the status and a
  progress track.
- **Live scores** from ESPN, theScore, Yahoo Sports, the league apps, FotMob or Google:
  for example `CHI 21 · 17 GRE`. Expanded, it shows full team names, a big score and the
  game clock.
- **Privacy dots** next to the island, like iOS: orange when an app uses the mic,
  green when one uses the camera, red while the screen is being recorded.
- **Low battery:** at 15% (the same moment One UI warns), "Low Battery 15%" appears
  in red. Tap it to open Battery Saver.

## Gestures

- **Double-tap empty wallpaper** to lock the phone. This needs the Dynamic Island
  switch on.
- **Two fingers down** opens Focus. **A three-finger tap** opens search and Commands.
- **Shake to…** (Settings ▸ Gestures): flashlight, camera, search, Focus or any app,
  from anywhere. Two firm shakes trigger it. Only the flashlight works while the phone
  is locked.

## Icons & pages

Settings ▸ Icons & pages:
- **Icon style:** Normal, *Tinted* (one colour from your wallpaper), *Glass*
  (pale, see-through, with a frosted rim) or *Mono*.
- **Page transition:** Depth, Flat, Cube, Carousel or Fade.

## Smarter search

Typos are forgiven: "spotfy" finds Spotify, "ytm" finds YouTube Music, "rout to
ohare" still routes, and "call mon" finds Mom.

## Focus triggers

When you hold a Focus to edit it, you can also set:
- **Place:** *Use my current location*, then choose 100, 200 or 500 m. The Focus
  turns on when you arrive and off when you leave. It needs location
  "Allow all the time".
- **Turn on when I open…:** pick apps (for example your games for Gaming). The
  Focus turns off again when you leave them.

## Updates

See **UPDATES.md** for the one-time setup. After that, every merge becomes an update
you can install from Kinetic.

## Unlock animation

When the screen wakes on the lock screen, the island becomes a small Face ID–style
square just under the camera, with a face that turns side to side. It stays above
the clock, and it disappears the moment you unlock. Android doesn't
tell apps when the scan starts or which method worked, so the animation follows
"screen on while locked" and "unlocked".

## Speed tip: run the "release" build

Debug builds (Android Studio's default) are noticeably slower, especially for
animations: the app runs with debugging hooks and isn't fully compiled. For
day-to-day use pick **Build ▸ Select Build Variant… ▸ app: release**, then Run.
It's signed with the same debug key, so it installs over the debug version.

## Vault & the Kinetic code

The Vault (drawer ⋮ ▸ Vault, or Settings ▸ Privacy ▸ Vault) keeps photos and videos encrypted inside Kinetic.

- **Kinetic code.** The first time, you choose a 6-digit PIN or a pattern. It protects the Vault *and* "Show hidden apps". It's separate from your phone's lock screen. Change it under Settings ▸ Privacy ▸ Change Kinetic code.
- **Wrong tries.** After 5 wrong tries Kinetic makes you wait 30 seconds, doubling each time (up to 15 minutes).
- **Adding.** "Add from gallery" encrypts the photos/videos you pick, then Android asks you to confirm deleting the originals. "Camera" takes a photo that goes straight into the Vault and never appears in your gallery.
- **Taking things out.** Open an item ▸ "Move to gallery" puts it back in Pictures/Kinetic or Movies/Kinetic.
- **Privacy.** Screenshots and the recent-apps preview are blocked, and the Vault locks the moment you leave it.
- **How it's protected.** Each file is encrypted with AES-256. The key is locked twice: once with your code and once with a key stored in the phone's secure hardware. A copied file is useless on another phone or without your code.
- **⚠️ No recovery.** If you forget the code, or uninstall Kinetic / clear its data, the Vault's contents are gone for good. Keep a backup of anything important elsewhere.

### Why not "just one fingerprint"?
Android only tells an app "a fingerprint on this phone matched". It never says *which* finger, and apps can't register their own fingerprints. So Kinetic can't limit secure things to one finger. That's why the Vault and hidden apps use the Kinetic code instead of fingerprints.

### Secure screenshot
Press **Volume Up, Up, Down, Down** quickly (within about half a second between presses). The island's padlock closes and the phone gives a short buzz. The screenshot is sealed straight into the Vault without asking for your code. It never appears in the gallery, recent files or the clipboard. Next time you open the Vault, it's there.

- It needs the Dynamic Island switch on (Accessibility), and the Vault set up. If you set up the Vault before this update, open it once so secure screenshots can start working.
- Turn it off in Settings ▸ Privacy ▸ Secure screenshot.
- Volume keys still work normally. Kinetic changes the volume itself, and the volume panel shows up a split second later after Volume Up. That pause is so it doesn't end up in your screenshot. The volume ends where it started.
- It doesn't run during calls or with the screen off. Apps that block screenshots (banking apps, for example) still come out black.
- How it's safe without a code: the screenshot is locked with a "drop box" key that can only lock, not unlock. The key that opens it is itself locked inside the Vault.
- If the gesture does nothing after updating, switch the Dynamic Island off and on again in Accessibility. Android asks once more because it now also handles the volume keys.

## S Pen writing, living wallpaper & plane spotter

### Write on the home screen (S Pen)
Pull out the S Pen and write anywhere on the home screen. Pause for a moment and Kinetic reads it:
- A **command** runs straight away: "mom" (calls if it matches a contact command like "call mom"), "timer 10 min", "flashlight", "planes", "route to O'Hare".
- An **app's name** opens that app ("spotify", "maps").
- **Anything else** opens search with what you wrote.

Fingers work exactly as before, and tapping an icon with the pen still opens it. Only pen *strokes* become ink. Handwriting is read on the phone itself. The first time, Kinetic downloads Google's English handwriting model (about 20 MB). Switch it off under Settings ▸ S Pen.

### Living wallpaper
Settings ▸ Living wallpaper:
- **Rain when it's raining:** streaks fall and the colours cool when it's raining where you are. This uses your rough location and the free Open-Meteo weather service, checked every 30 minutes.
- **Battery tide:** a glowing waterline. Full battery means high tide. It turns green while charging and red when low.
- **Fireflies:** one firefly drifts around for each app with unread notifications.

### Plane spotter
Open it from the app list ⋮ ▸ Plane spotter, or write/type "planes". Point the camera at a plane. When it lines up with the circle, it locks on and shows the flight number, airline, where it's flying from and to, altitude, speed, distance and aircraft type. If nothing is in view, it tells you which way to turn to find the nearest plane.

It uses your location, the compass and live flight data from the community networks adsb.lol / adsb.fi, plus routes from adsbdb.com. If labels drift sideways, the compass needs calibrating: wave the phone in a figure 8. Some small private planes don't share a route.

## Mini assistant (write with the S Pen or type in search)

**Do things**
- "open spotify" (typos are fine; hidden apps stay hidden)
- "screenshot" · "secure screenshot" (straight into the Vault)
- "record video" (camera opens in video mode; tap record) · "take a photo" · "selfie"
- "text mom running late". Typed in search, **Send** sends it right away. Written with the pen, it opens in search first so you can check it before sending. If Android won't allow Kinetic to send texts, Messages opens with the text typed in.
- "remind me to call grandma at 6" (labelled alarm) · "remind me to flip the laundry in 40 min" (timer)
- "lock" · "notifications" · "quick settings" · "recent apps" · "bluetooth" · "settings" · "kinetic settings" · "wallpaper" · "focus" · "vault" · "search for …"

**Ask things** (the answer appears where you wrote, or as a card in search)
- "what's the weather" · "will it rain" · "do I need an umbrella"
- "when's my dentist appointment" · "what's next" (asks once for calendar access)
- "battery" · "what's the date" · "time in Tokyo"
- "15% of 84" · "12 x 7" · "5 miles in km" · "350 F to C" · "2 cups in ml"
- "where is UA1234": live altitude, speed, route and distance from you
- "flip a coin" · "roll a dice" · "roll d20"

## Face unlock animation
When the screen wakes, Kinetic watches the phone's real lock state. The tick appears the moment face (or fingerprint) unlock succeeds. If you stay on the lock screen, the padlock opens there. If it hasn't worked after about 3 seconds, the face icon shakes and fades.

The scan only shows when the phone is held up. It doesn't show when the phone is flat on a table or in a pocket (it uses the motion and proximity sensors). If Smart Lock already unlocked the phone, the padlock simply opens.

## Island upgrades (Batch 2)
- **Island stacks:** when two or more things are live (music, timer, directions, a delivery, a score), swipe sideways on the island to bring the next one to the front. Little dots show which one you're on.
- **Progress bars:** any app's download, upload or install progress shows in the island with a percentage. Pull it down for the full bar. You can switch this off in Settings ▸ Dynamic Island ▸ Progress bars.
- **My teams:** in Settings ▸ Dynamic Island ▸ My teams, type your teams (e.g. "Bears, Cubs"). Only their games show, and the island bounces with a buzz when the score changes.
- **Island look:** Black (default), Glass (a dark see-through finish with a thin edge) or Outline (an edge in the colour of whatever is playing).
- **Music glow:** a soft, breathing glow in the album's colours around the island while music plays.

## Quick wins (Batch 1)
- **Number badges:** a red unread count on app icons that have a notification ring. Switch it off in Settings ▸ Home ▸ Number badges.
- **"New" folder:** apps you install wait in a New folder in the app list for a week, then join the normal list.
- **Charging:** the island shows "Full at 11:40 PM" once Android has worked out the estimate.
- **Earbuds & headphones:** when they connect, the island shows their name and battery (if they report it).
- **Voice search:** hold the Search pill in the app list and say a command, an app or a question.

## Privacy (Batch 3)
- **Decoy code:** Settings ▸ Privacy ▸ Decoy code. It's a second code (the same type as your real one) that opens a separate, fake Vault. If someone makes you unlock, they see only what you put in the fake one. The decoy never shows hidden apps or opens locked apps.
- **Intruder photo:** after 3 wrong codes in a row, the front camera quietly takes one photo. It goes straight into the real Vault, named "Intruder" with the date and time (needs camera permission, e.g. from the plane spotter). It's on by default; switch it off in Settings ▸ Privacy.
- **Lock apps:** long-press any app ▸ Require Kinetic code. Opening it from Kinetic (home, the app list, search or the S Pen) then asks for your code first. Opening it from recent apps or another app's link doesn't, because Android doesn't let launchers block those.

## Plane spotter extras (Batch 7)
- **Logbook:** every plane you lock onto is saved (the same flight counts once a day), with its airline, route, aircraft type and time. Tap **Logbook** for your totals, most-spotted aircraft types and recent sightings.
- **United:** shows only United flights (United mainline plus United Express from GoJet, CommuteAir and Mesa).
- **Radar:** a night view that doesn't need the camera. You're in the middle and the way you're facing is at the top. Planes show as glowing dots with their heading, and rings mark 10, 20 and 35 miles. Turn until a plane is straight ahead to lock onto it. It also turns on automatically if the camera isn't allowed.

## Wallpaper & Focus (Batch 6)
- **Snow, fog & wind:** snowflakes drift down when it snows, a slow haze rises when it's foggy, and rain slants (and snow drifts) with the real wind. Settings ▸ Living wallpaper.
- **Sunset & moon:** colours warm up around your real sunrise and sunset. At night the wallpaper dims slightly and the real moon, in today's phase, glows in the top-right corner.
- **Focus timer:** write or type "focus 25 min" (or "study 45 min", "pomodoro 25 min"). Your Study/School/Work Focus turns on, a 25-minute timer starts, and the Focus turns itself off when the time's up.

## iOS-style screens (Batch 5)
- **StandBy:** put the phone on the charger and turn it on its side (from the home or lock screen), and leave it still for a couple of seconds. You get a big clock with the date, your next event and the battery level. Swipe sideways for your photos or your calendar. Late at night or in a dark room it all turns deep red. To leave, unplug, stand the phone upright or swipe up. Settings ▸ Home ▸ StandBy.
- **Control Center:** on the home screen, swipe down from the top-right corner. It has Wi-Fi, internet, Bluetooth and airplane mode, music controls, flashlight, Focus, timer, camera, calculator, screenshot, Vault and settings, plus brightness and volume sliders. The brightness slider asks once for "Modify system settings". Swiping down anywhere else still opens the normal notification shade.
- **App Library:** in the app list, tap ⋮ ▸ App Library view. Every app is sorted into groups (Social, Games, Productivity…). Tap a big icon to open it, or the little grid for the whole group.
- **Search:** "define serendipity" gives a definition, and "Mom's birthday" shows the date, how many days away it is and how old they'll turn.
- **Smart Rotate** was already built in: widget stacks flip to music while it plays and to calendar or weather in the morning.

## S Pen extras (Batch 4)
- **Shapes:** Settings ▸ S Pen ▸ Shapes. Give a heart, circle, check, star or triangle a command (e.g. heart → "call mom"). Drawing that shape in one stroke on the home screen runs the command.
- **Sticky notes:** write "note buy milk" (or type it in search). A yellow sticky with your handwriting appears on the first home page. Swipe it sideways to throw it away.
- **Maths with steps:** write "2x + 5 = 17". The island shows "Subtract 5 → Divide by 2 → x = 6".
- **Command chains:** Settings ▸ S Pen ▸ Command chains. Make one name run several commands, one per line (e.g. "gaming mode" = "focus 60 min" then "open roblox"). Write or type the name to run them all in order.

## More commands (S Pen or search)
**Music:** "next", "previous", "pause", "resume", "what's playing" · "spotify lofi beats" / "play Taylor Swift on spotify"
**Sound & screen:** "volume 40", "louder", "quieter", "mute", "unmute" · "silent", "vibrate", "ring" · "dnd on/off" · "brightness 70", "brighter", "dimmer"
**Inside apps:**
- "coffee near me" / "maps target" (Maps)
- "uber to the airport" / "lyft home"
- "whatsapp mom running late"
- "translate where is the bathroom to spanish" / "how do you say thank you in finnish" (Google Translate)
- "add event dentist tomorrow at 3pm" / "schedule practice friday at 6" (calendar)
- "keep buy milk" (Google Keep) / "samsung notes ideas for video" (Samsung Notes)
- "youtube.com" / "go to wikipedia.org" (any website)
- "voice memo" (Voice Recorder)
**Settings:** "hotspot", "battery saver", "airplane mode", "display", "storage", "gps"
**Answers:** "where am I" · "tip 20% on 45" / "tip 18% on 120 split 4" · "days until christmas" / "countdown to july 4" · "random number 1 to 50"

**Permissions:** when a command needs something you haven't allowed yet (contacts, location, silent mode, brightness, music controls…), the Dynamic Island drops down with an **Allow** button. Tap it: Android asks, and the command runs as soon as you say yes. For Do Not Disturb, brightness and music controls, it opens the right settings page; switch Kinetic on there and try the command again.

## Commands in the Dynamic Island
With the island on, S Pen commands now happen in the island instead of opening search:
- **Texts and calls** drop down with **Send/Call** and **Cancel** ("text mom hello" → "Text Mom: "hello"" [Cancel] [Send]).
- **Missing permissions** drop down with **Allow** / **Not now**, then carry on by themselves (e.g. Allow contacts → then the Send prompt).
- **Answers and results** drop down for a few seconds.
- **Anything it doesn't understand** drops down with **Search** (Kinetic search) and **Web**.

New commands:
- "screen time" (today's total and top apps; asks once for usage access)
- "storage left" · "what did I miss" (unread count per app) · "clear notifications" (asks first)
- "share my location with mom" (a Maps link, confirmed in the island)
- "copy 555-0123" (to the clipboard)
- "how far is Chicago" · "sunset" / "sunrise" · "moon phase" · "planes nearby" (count plus the closest flight)
- "tell me a joke" · "magic 8 ball will I pass my test" / "should I get pizza"

## Commands, part 3 (write these with the S Pen or type them in search)

**Doing things in one line**
- After you text someone "be there in 10", the island offers a reminder in 10 minutes.
- `reply on my way` answers your newest message notification. `call back` returns your missed call (or opens call history). `read it` reads your newest notification out loud.
- `snooze notifications 1 hour` turns on Do Not Disturb and turns it off again by itself.
- `what's my ETA` / `send my ETA to mom` (while Google Maps directions are running).

**Your stuff**
- `remember I parked on level 3` saves it with where you are; `where did I park` shows it with a Map button. Works for anything: `remember the wifi password is …` then `what's the wifi password`. `forget parking` clears it.
- `last photo`, `send last photo to mom`, `photos from yesterday`.
- `my schedule`, `my schedule tomorrow`, `schedule friday` (includes homework due that day).

**School**
- `homework math page 42 due friday` saves it and reminds you at 7 pm the evening before. `homework` lists it; `done math` ticks it off.
- `save spanish word gato = cat`, then `flashcards spanish` quizzes you in the island (Show → Next).
- `stopwatch`, `lap`, `stop`. The island shows the time when you write lap/stop (it is not a live ticking counter).
- `school days until summer` (weekdays only; holidays aren't known). Set the date with `summer starts june 4`.

**Planes**
- `metar KORD` (or `metar ORD`): the raw report plus plain English.
- `what's that plane` opens the plane spotter. `phonetic Gabriel` spells it Golf Alpha Bravo… `FL350` → 35,000 ft.

**Quick tools**
- `split 84 between 3`, `15% off 60`, `time zones: Chicago, London, Tokyo`, `pick for me: pizza, tacos, sushi`.
- `level`, `ruler`, `decibels` open a tools screen (the sound reading is approximate: phone mics aren't real sound meters).

**Smarter commands**
- `again` repeats your last command. `undo` puts back the last volume, brightness, ringer or Do Not Disturb change.
- Writing shortcuts: `shortcut m = call mom`, or Settings → Writing shortcuts.
- If you write the start of a command you've used before ("ca"), the island offers to finish it ("call mom?" → Do it).

## "What can I write?" (all commands)
- Write `help`, `?` or `commands` (or open **Commands** in the app list, or Settings → All commands).
- Every command is grouped (People, Notifications, Remember things, School, Planes…), searchable, and has a **Try** button. Your own shortcuts, chains and recent commands appear at the top under "Yours".

## Island fix
- The island's contents could fade out and stay invisible after pulling it open or closed (leaving an empty black pill or box). The fade-back no longer gets cut short, and a safety check restores the contents whenever nothing is being pulled.

## Island: live activities, sliders and celebrations
- **Live stopwatch**: `stopwatch` now counts live in the island. Pull it down for **Lap** and **Stop** (or write `lap` / `stop`).
- **Focus ring**: `focus 30 min` shows a ring that empties in the island (pull down for **End now**). When it finishes: a chime and confetti.
- **Up next**: 15 minutes before a calendar event, the island counts down to it (pull down for **Open** / **Hide**). Settings → Island → Up next.
- **Volume slider**: the volume buttons show Kinetic's slider in the island instead of One UI's panel (calls still use One UI's). Settings → Island → Volume slider.
- **Brightness slider**: shows when brightness changes while auto-brightness is off (with auto-brightness on it would pop up all day).
- **Rain alerts**: "Rain starting in about 15 min" (checked every 20 minutes while the screen is on, at most once every 3 hours). Settings → Island → Rain alerts.
- **Plane watch**: `plane watch` — for the next hour, planes passing within about 4 miles pop up with their route and altitude (tap to open the plane spotter). `plane watch off` stops it.
- **Track a flight**: `track UA123` — follows it live (climbing / cruising / landing soon, altitude, speed) and celebrates when it lands. `stop tracking` ends it.
- **Celebrations**: confetti when you finish homework (`done math`), a Focus session, a flashcard deck, or a tracked flight lands.
- **Progress bars** now have a ring around the app icon, and a "✓ done" when they finish.
- Already there from earlier: charging, earbuds, silent/vibrate and low-battery pop-ups.

## Kinetic status bar (replaces Samsung's, moves with the island)

**One-time setup (hide Samsung's bar):**
1. Install **Good Lock** from the Galaxy Store, then the **QuickStar** module inside it.
2. QuickStar → turn it on → **Visibility of indicator icons**: turn everything off.
3. QuickStar → **Clock settings** → position/visibility → **Hide**.
4. Samsung Settings → Notifications → (Advanced settings) → **Show notification icons** → None (Kinetic shows its own).

**Turn on Kinetic's:** Kinetic Settings → Dynamic Island → **Kinetic status bar**.

What it shows:
- Left of the island: the time (your 12/24-hour setting) and up to 3 notification icons (a dot if there are more). On the lock screen: your carrier name instead of the time (the lock screen already has a big clock).
- Right of the island: Do Not Disturb moon, vibrate/silent, signal bars, Wi-Fi or 5G/LTE, and a battery pill with the percentage inside (green while charging, yellow on power saving, red at 15% or less).
- Each side slides and fades as the island grows, frame by frame, and comes back as it shrinks.
- **Text colour:** Auto checks whether the top of the screen is light or dark (when you switch apps and every 10 seconds) and uses black or white text. You can force White or Black in Settings.
- Full-screen videos and games hide it, like Samsung's.

Notes: 5G/LTE needs Android to share the network type; if it doesn't on your phone, only the signal bars show. Swiping down from the top still opens Samsung's notification shade.

### Status bar polish + volume buttons
- The status bar now reaches out to the screen edges like One UI (time on the far left, battery on the far right), with tidier spacing.
- The battery is always plain white (black on light apps) with the number inside; it only turns red at 5% or less.
- Volume buttons: the island slider appears instantly on every press (it used to wait ~half a second when Secure screenshot was on), and **holding** a button keeps changing the volume, using your phone's own key-repeat timing (first repeat after about 0.4 s, then a step every ~50 ms).
- Secure screenshot (Up, Up, Down, Down) still works: the slider slides away just before the capture, so it isn't in the screenshot.

### Volume, battery and flashlight
- Volume buttons now change **media volume** when nothing's playing (and always while the phone is on silent/vibrate, since the ringtone can't move then). Choose Settings → Island → **Volume buttons change: Media / Ringtone**. The slider follows the volume you're actually changing.
- The battery number is a little bigger and is **cut out** of the battery (you see the background through it), like iOS.
- **Flashlight in the island:** whenever the flashlight is on (from Kinetic, Samsung's Quick Panel, a shake or a command), the island shows it with a brightness ring. Pull the island down for **Off**, **Dimmer** and **Brighter** (your phone's flashlight has several brightness steps).

### Flashlight like iOS 18, drag into folders, uninstall, busy status bar
- **Flashlight:** when it's on, the island shows a small flashlight icon. **Tap** it to open a top-down flashlight shining its beam downward. **Drag down** for brighter (the beam reaches further) and **up** for dimmer, with a tick for each step. **Tap the flashlight** to switch it off or back on. Tap anywhere outside to close it. While the flashlight is on, swiping up/down on the island controls the light instead of opening/closing the island. (Android phones can't change the beam *width* like iPhones with adjustable flash, so that part isn't there.)
- Pulling the island open now works for Kinetic's own live items too (stopwatch, Focus, flights…); before, they snapped back.
- **Folders:** hold an app, then keep holding and **drag it onto a folder**, on the home screen or in the app list. The folder grows as you hover and the phone ticks; let go to drop it in. The "Add to…/Move to…" lists are gone from the menus.
- **Uninstall:** in the long-press menu (and the app's full menu) for apps you installed. Phone apps that came with the phone can't be uninstalled, so they don't show it.
- **Status bar while the island is busy:** only the time and battery stay, each centred in the space between the island and the screen edge; everything comes back when the island shrinks.

### Fixes: YouTube island, flashlight beam, dragging, busy status bar
- **YouTube playing in the background:** the island no longer disappears after a couple of seconds. YouTube's little picture-in-picture window used to count as "YouTube is open", which hides the song. Now only full-screen apps count.
- **Flashlight:** the flashlight now sits at the bottom of the open island and shines **up**, away from you. The beam follows your finger smoothly as you drag (up = brighter and longer, down = dimmer) and settles on the nearest brightness step when you let go.
- **Dragging apps into folders** no longer cancels as soon as you move (the long-press menu was swallowing the rest of the touch).
- **Status bar while the island is wider:** each side is centred in its gap and fits in as many icons as there's room for. Left: time first, then notification icons. Right: battery first, then Wi-Fi/5G, signal, silent/vibrate, Do Not Disturb.

### Flashlight bounce, grey status bar, automated tests
- **Flashlight brightness no longer bounces back** while you drag. Samsung briefly reports the light as "off" and then "on at full" while it changes brightness; Kinetic now ignores those blips for a moment and sends at most one change every 90 ms.
- **Grey status bar text fixed:** the "more notifications" dot wasn't counted when checking what fits beside a wider island, so that side half-faded. Now every item is measured, and items are dropped (least important first) instead of fading.
- **Automated tests** now run in every build check (on a computer, no phone): every example in the "help" list, typical commands (calls, texts, flights, school, quick tools), odd inputs that must not crash, timers/clock text, and the status bar fitting on hundreds of island widths. They already caught one bug: "track UA123" was looking up the wrong flight (it searched for "UA123" instead of United's real callsign "UAL123").

### Kinetic's Control Center removed
- Kinetic's own Control Center is gone (Android's is good enough). Swiping down from the **top-right corner** of the home screen now opens **Android's Quick Settings** (the toggles) directly; swiping down anywhere else still opens the notification shade. The flashlight still shows in the island however you turn it on.

### Secure video (videos straight into the Vault)
- **No code needed to record:** write `secure video` (also "private video", "record a secure video", "record video to the vault"), or try it from the help list. A full-screen camera opens: tap the red button to record, tap again to stop. It flips between front and back cameras with ⟲. It also works over the lock screen.
- The video is recorded into Kinetic's private storage (never the gallery), sealed with the Vault's lock, and the unsealed copy is wiped. The island says "Secure video saved to the Vault". You need your Vault code to watch it; it shows up the next time you open the Vault.
- Leaving the camera (home button, screen off) stops and saves the recording.
- The screen can't be screenshotted or shown in Recents while it's open.
- **Inside the Vault:** there's also a new **Video** button next to Camera, which records with your camera app straight into the Vault.
- The Vault needs to have been opened once before secure video works (that sets up its lock).

### Screenshot preview and Kinetic home bar
**Screenshot preview (iOS-style):** after you take a normal screenshot, a preview drops out of the island for about 6 seconds: the picture (tap it to open) plus **Edit**, **Share** and **🔒 Vault**.
- *Vault* seals a copy into the Vault (no code needed), then Android asks once to delete it from the Gallery.
- Needs photo access: Settings → Island → **Screenshot preview** (tap it to allow).
- Turn off Samsung's own toolbar so only Kinetic's shows: Samsung Settings → Advanced features → Screenshots and screen recordings → **Show toolbar after capturing** → off.

**Kinetic home bar:** Kinetic's own bar at the bottom of the screen.
- Glows in the album's colours while music plays, pulses green during a call, takes on your Focus colour, and a green fill sweeps across when you plug in the charger. Otherwise it's plain white (black over light apps).
- It never takes touches, so swiping up for home and recents works exactly as before.
- **Setup:** Good Lock → **NavStar** → turn on and hide Samsung's gesture hint (the bottom bar). Then Kinetic Settings → Island → **Kinetic home bar**.

## The living sky: moon, stars, planes, space station, clouds
All of these show on the **lock screen only** by default. Kinetic Settings → Living wallpaper → **Show the sky on: Lock screen / Both / Home / Off**. Fades in when you lock and out when you unlock.

- **The moon:** its real phase for tonight (crescent, half, full…), with the dark "seas", shaded craters, a bright Tycho-like crater with faint rays, a rounded edge, the dark side faintly visible (earthshine) and a glow that's stronger near full moon. It sits behind clouds.
- **Stars & planets:** about 340 stars (the 80 brightest at their real positions, plus a faint field) and Venus, Mars, Jupiter and Saturn, worked out for your location and the exact time. The view faces **south**: the horizon is near the bottom of the screen, straight up is near the top, east on the left. They turn slowly through the night, twinkle (more near the horizon; planets hardly at all), fade near the horizon and hide behind clouds. Optional faint lines for Orion, the Big Dipper and Cassiopeia.
- **Clouds:** drifting clouds from the real cloud cover: white by day, dark at night, warm at sunset. Rain, snow and fog now follow the same "Show the sky on" setting.
- **Planes:** real planes within about 25 km, placed where they really are in your sky and moving smoothly between updates (every 12 s while the lock screen is on). At night: a steady **red light on the left wing** and **green on the right** (from the plane's real heading), **white strobes** double-flashing on the wing tips and a **red beacon** on the body. By day: a tiny dark speck with a **contrail** behind high-flying planes.
- **The International Space Station:** when it passes over at night, a steady bright point gliding across (no blinking). Checked more often while it's within range.
- Planes and the station are only looked up while the sky is actually on screen (screen on, lock screen), to save battery and data.
- Turn each part on or off in the same section: Stars & planets, Constellation lines, Planes & space station.

### Emoji-free + moon behind clouds
- Kinetic is now (mostly) emoji-free: the island, the S Pen answers, the help list and the secure video screen use plain single-colour symbols instead of colourful emoji (or none). E.g. the screenshot preview's button is just "Vault".
- When it's cloudy, the moon no longer shows as a dim grey disc: the disc fades out and a soft patch of moonlight glows through the clouds (brighter near full moon), like the real thing.

## Polish: problem reports, battery, settings
**Report a problem:** write `report problem` (or Settings → Battery & help → Report a problem). Kinetic makes one text file with:
- the phone model, Android version and Kinetic version,
- what's switched on and allowed (island, notification access, permissions, power saving),
- Kinetic's settings (not your location, notes, homework or Vault),
- Kinetic's own log of crashes and errors (kept on the phone, about the last few hundred problems),
- the system log for Kinetic.
Then the share sheet opens so you can send it (e.g. save it and attach it in a chat). Nothing is ever sent by itself.

**Battery:**
- The wallpaper draws at 30 fps while nothing on it moves, and at your screen's full rate (your 60 Hz) when you touch it or it reacts. Choose **Always smooth** in Settings → Battery & help if you prefer. It always follows your screen's refresh rate and resolution (your HD+).
- Power saving mode: wallpaper at 30 fps, plane/space station look-ups and the status bar's colour checks pause.
- The status bar checks the screen colour when you switch apps, plus every 30 s (was 10 s).

**Settings:**
- A **search box** at the top: type e.g. "volume" or "moon" and only matching settings stay.
- The long Dynamic Island section is split into **Dynamic Island** (look), **What shows in the island**, and **Status bar, home bar & buttons**.
- New **Battery & help** section at the bottom.

### Edge-case sweep (round 1)
- **Survives restarts:** a running stopwatch (with its laps), a plane watch and a tracked flight now carry on if Kinetic is restarted (an update, Android closing it, or a phone restart). Focus sessions already did.
- **Two live things at once** (e.g. stopwatch + Focus, or a tracked flight + the flashlight): the second one now shows as the little bubble beside the island; swipe the island sideways to swap which one is in front. Before, the second one was hidden.
- **The open island closes cleanly** when the thing it was showing ends (e.g. you stop the stopwatch while it's open), instead of the next thing suddenly appearing opened. It also folds up when the screen turns off.
- **Volume holding:** if the screen turns off while a volume button is held, the repeating stops straight away.
- Full-screen videos: confirmed the island hides (thanks for checking).

### Island animations + swipe away
- **Swipe up to dismiss:** any message or question in the island (e.g. the "Search / Web" one after writing something with the S Pen that isn't a command) can be swiped up and away. The island shrinks back to the pill under your finger and lets go when you release.
- **Cleaner opening and closing:** growing is slightly bouncy, with the height trailing the width a touch so it "pours" open; shrinking is quicker and settles without wobbling. The old content melts away quickly and the new content settles in from a little smaller with a soft blur, anchored at the top so nothing jumps.
- **Animated switching:** swiping sideways between live things (music, stopwatch, Focus, flights…) slides the new one in from the side you swiped. Switching between two kinds of message, or two live things, now animates instead of just changing.
- **More response:** a small bounce whenever a new message or pop-up arrives (not for the volume slider or face scan).

### Edge-case sweep (round 2)
- **After a restart or update:** a Focus session or "snooze notifications"
  that was running still ends on time (if it should have ended while the phone
  was off, it ends as soon as the phone is back on). Homework reminders are set
  again, and a reminder for homework you already ticked off stays quiet.
- **No internet:** lookups (weather, definitions, METAR, "how far is …") say
  "You're offline" instead of a confusing error. Update downloads give up on a
  dead connection instead of hanging, and say why.
- **Permission refused:** Kinetic says what it needed. If Android has stopped
  asking (you said no twice), Kinetic opens its Settings page so you can allow
  it there.
- **Low storage:** the Vault camera, Vault video, "Move to Vault" and secure
  screenshots now tell you when storage is full instead of failing silently.
  Anything that couldn't be moved stays in your gallery. Secure video won't
  start with less than about 300 MB free, and stops itself before it fills the
  phone, so there's always room to seal it. Updates check for space first.
- **Secure video:** sealing finishes even if you leave the screen straight
  away, and half-written files are always cleaned up.

### More automated tests
- The build check now also tests the island's choices (what shows in front,
  what shape, how swipes rotate the stack), picking things back up after a
  restart (stopwatch, plane watch, tracked flight), and thousands of odd or
  random commands.
- Those tests found and fixed: "split 84 between 99999999999" and "random
  number between 1 and 99999999999" crashed, and a stopwatch could count
  backwards if the phone's clock moved back.

### Startup and memory
- The home screen no longer waits for Focus schedules and place alerts to be
  set up when it opens; that now happens in the background, once.
- Pictures are always opened at the size they're shown. Before, a fallback
  path could try to open a 200-megapixel photo at full size (about 800 MB),
  for example a Vault thumbnail or a StandBy photo, and crash.
- Opening a very large photo in the Vault shows nothing instead of crashing if
  the phone runs out of memory.
- Checked: every sensor, receiver and observer Kinetic starts is stopped again,
  and the caches it keeps have limits.

### Every "add" now has a "remove"
- **Sticky notes:** `my notes` lists them. Remove one by tapping it (the island
  asks), swiping it sideways, or writing `remove note milk`. `remove note`
  removes the newest; `clear notes` removes all (asks first).
- Fixed: up to 6 notes were kept but only 4 showed, so notes 5 and 6 were
  hidden and couldn't be removed. Now 4 are kept, and the island tells you when
  a new note replaces the oldest. Fixed: writing "sticky notes" made a note
  saying "notes".
- **Also new:** `what do you remember`, `forget <anything>` (before, only the
  parking spot could be forgotten), `remove word gato` (flashcards),
  `remove shortcut m`, `end focus`, `unsnooze`, `remove homework math`.
- A new automated test checks that every add/turn-on command has its remove.

### Sideways (full-screen videos and games)
- The island hides when the phone is sideways, but Kinetic used to keep
  sending things to it, so they vanished. Now, while sideways:
  - **Volume buttons** show Samsung's own volume panel (Kinetic's slider comes
    back when you turn the phone upright). "volume 40" and the other volume
    commands do the same.
  - **Messages and questions** from commands, reminders and the Vault show as
    a short message at the bottom instead of disappearing. Questions that
    need a button do the action straight away, or open the usual screen.
  - **Secure screenshot** says "Saved to the Vault" with a short message (the
    padlock is in the hidden island).
- Fixed: if the island started while the phone was already sideways (for
  example after an update during a game), it stayed visible in the wrong place
  until the phone was turned.

### Sideways status bar, sideways screenshots, island-off notice
- **Sideways:** swipe down from the top edge (the way you bring back Android's
  bars in a full-screen video or game) and Kinetic's time and battery slide in
  across the top for about 3.5 seconds, over a soft dark shade, then fade away.
  They never show by themselves.
- **Sideways screenshots:** the preview lives in the hidden island, so a short
  "Screenshot saved" message shows instead.
- **Island switched off:** if Android or an update turns the Dynamic Island
  off, Kinetic shows one notification (or a message, if notifications are off)
  when you next open the home screen or restart. Tap it to switch the island
  back on.

### Island upgrades (December)
- **Smooth pulls:** pulling the island open or closed is smooth however fast
  you go. Before, a quick pull made it blink out for a moment and slide back in
  from the edge (its window shrank for a frame when you let go).
- **Resting pill:** tap or hold for the glance view (weather, next event, phone
  and earbud battery). Swipe left or right for a quick action you pick in
  Settings ▸ Resting pill (flashlight and 5-minute timer by default). Pulling
  down on it still opens the notification shade.
- **Music bars follow the beat** (needs one permission, see the manual).
- **Charging and earbuds** show a bigger card with a filling ring.
- **Flight day:** flights in your calendar become a live activity (countdown,
  boarding, gate, in-air progress that works in airplane mode).
### Custom icons
- Kinetic now has its **own icon set**: 114 clean, rounded line icons in one
  style (timer, calendar, weather, plane, padlock, Vault, bell, music, school,
  flashcards, dice, settings and many more). They take the colour of wherever
  they sit, so they match the island, the wallpaper and Focus colours. App
  icons are not changed.
- Where they show: the Dynamic Island (messages, questions, celebrations,
  stopwatch / Focus / plane / flight / "up next" live activities), the Kinetic
  Command card in search, the search results, the "What can I write?" list
  (one icon per group), the pen's message pill, Focus modes, Settings (an icon
  beside every section and a proper arrow on links), the app quick menu (App
  info, Edit home, Remove, To home, Uninstall), the Vault (video badges, the
  code keypad's delete key, the secure camera's close and flip buttons),
  Plane spotter, StandBy's battery, Tools (Level, Ruler, Sound) and the
  airplane-mode mark in the status bar.
- No emoji: anything that used to be an emoji or a text symbol is drawn as
  one of these icons instead (an emoji with no icon is still left out).
- See them all in `docs/icons-preview.png`.

### Island polish (from the flashlight video)
- **Open and close:** tapping the island open or closed no longer shows an
  empty black box for a moment. Each shape's content is laid out at its final
  size, and the growing outline reveals it while the old content fades out at
  the same time.
- **Flashlight:** a shorter drag covers off to full; the bottom end switches it
  off and the top end is full brightness, with a firmer buzz at each end.
  Dragging up from off switches it on again.
- **Live icons:** the flashlight's brightness meter, the second-activity
  bubble, trips and scores now redraw the moment they change (some only
  updated when something else on the island changed).
- **Tap away to close:** tapping outside now also closes the glance, pop-up
  cards and notifications, not just big live activities, and a tap in another
  app counts too, in case Android doesn't report the outside touch.

### Island live extras: rain in minutes, countdowns, download speed
- **Rain in minutes** (replaces the old "Rain alerts" pop-up): "Rain in 12 min"
  or "Rain stops in 20 min" as a live activity, with a bar chart of the next
  2 hours when you pull it down. Open-Meteo 15-minute data, checked every 10
  minutes while the screen is on.
- **Countdowns:** `countdown to christmas`, `countdown to my trip on march 3`,
  `countdown to mom's birthday` (found in the calendar). Up to 3, confetti
  when they arrive, gone the next day. `countdowns`, `remove countdown …`, and
  a list in Settings.
- **Download speed:** while something big downloads or uploads, the speed,
  progress and a 30-second chart. Settings switch "Download speed".
- Live activities can now carry a small bar chart (`Live.bars`).
### Island Studio and Cloud Hopper
- **Island Studio** (Settings ▸ Dynamic Island ▸ Island Studio): a live preview
  of the island plus its look, corner roundness (pill to squircle), resting pill
  width and height, an outline glow colour (None, Orange, Blue, Green, Purple,
  Pink, White, Album colours, Custom) with strength, an animation style
  (Snappy, Bouncy, Smooth) and optional soft open/close clicks. Changes apply to
  the real island right away. Code: `island/IslandStyle.kt`,
  `ui/IslandStudioActivity.kt`; the island reads its springs, corners and glow
  from `IslandStyle`.
- **Cloud Hopper**, a tiny plane game in the opened island (hold to climb, let
  go to sink, best score saved). Start it with "play a game", the Studio's
  button, or the new **Mini game** swipe choice. Push up or tap outside to stop.
  Code: `island/IslandGame.kt` (`IslandAlert.Game`, which has no auto-fold timer).


### Island: one-time codes, smart clipboard and drop shelf
- **One-time codes:** codes in text, email, bank and sign-in notifications show
  big in the island with **Copy** (12 seconds, swipe up to dismiss). Never on
  the lock screen; shown after unlocking instead. Detection is in
  `island/CodeFinder.kt` with tests in `CodeFinderTest`.
- **Smart clipboard:** copying a flight, parcel number, address, link, phone
  number or email offers Track / Track package / Directions / Open / Call /
  Email. It reacts to "Copied" messages and Copy-button taps (the island's
  accessibility service now also receives notification-state, click and
  announcement events for this), then briefly focuses a 1×1 invisible window to
  read the clipboard. Samsung may show "Kinetic pasted from…". Detection is in
  `island/ClipSense.kt` with tests in `ClipSenseTest`.
- **Drop shelf:** drag photos, links or text onto the island to keep them for
  an hour; drag them back out into any app. Photos are copied to
  `cache/shelf/` and shared through the existing `vaultfiles` FileProvider.
  A tiny invisible activity (`ShelfDropActivity`) takes Android's drag-and-drop
  read permission for dropped photos.
- New switches in Settings ▸ What shows in the island: **One-time codes**,
  **Smart clipboard**, **Drop shelf** (all on by default).
- After updating, Android may need the Dynamic Island switched off and on once
  (Accessibility settings) before the smart clipboard hears "Copied" messages.


### Download speed moved to Developer options
- It popped up for every YouTube Short or TikTok reel, so it's now in a new
  **Developer options** section at the bottom of Settings, and off unless you
  switch it on there.

### Pulse Bar: the island as its own app
- The same code now builds two apps: **Kinetic** (the launcher) and **Pulse
  Bar** (the island on its own, for any home screen). Pulse Bar has no Vault,
  home screen or wallpaper. See docs/PULSE_BAR.md.
- Android Studio: pick `kineticRelease` or `pulsebarRelease` under Build ▸
  Select Build Variant. GitHub releases carry both APKs, and each app's
  updater takes its own.
- Kinetic's island stays off while Pulse Bar's island is switched on.

### Quick capture and face down (Kinetic and Pulse Bar)
- Volume Up, Down, Up, Down: quiet photo (Gallery album named after the app).
- Volume Down, Down, Up, Up: start/stop an audio recording (Recordings folder).
- Double-tap the resting pill: Record, Photo, Flashlight, Timer.
- Face down: Do Not Disturb by default (or Vibrate / pause music), undone when
  you pick the phone up. All in Settings ▸ Gestures & capture.
- New commands: `quiet photo`, `start recording`, `stop recording`.

### Smoother pull open and close (Kinetic and Pulse Bar)
- The outline glides after your finger instead of jumping to it, and carries on
  at the same speed when you let go.
- What's inside fades by how far the outline has really got, so the island is
  never empty part-way and an open card no longer dims for a moment.
- Closing: the card's content no longer slides out of the top, and the small
  text no longer drops in late. (The motion is in `PullMorph.kt`, with tests.)

### Flights and boarding passes (Kinetic only)
- New Flights app, home and lock screen widget, **Boarding pass** quick-settings
  tile and full-screen pass over the lock screen. The island opens the pass on
  the day of the flight. Code: `flights/`, with tests.
- New library: ZXing core (reads and draws barcodes on the phone).
- Lock screen widget on Samsung: Good Lock ▸ LockStar ▸ App widgets.

### Search from the island (Kinetic and Pulse Bar)
- Pull down on the resting pill (or on an open live activity): a drop stretches
  out of the island and snaps open into a search bar. Notifications still open
  by pulling down beside the island, or change it in Settings ▸ Resting pill.
- Plain black for now. AI answers come next. Code: `search/`, with the motion in
  `DropMotion.kt` tested frame by frame.

### AI answers in island search (Kinetic and Pulse Bar)
- Questions are answered on the phone by Gemma 4 E2B (Apache 2.0) through
  LiteRT-LM. Gemini Nano was the first plan, but Google's terms for using it in
  other apps are 18+, and rule out apps under-18s are likely to use.
- The model runs in its own process (`:ai`), so running out of memory can't take
  the island or home screen down. It tries the graphics chip, then the processor.
- `AiModel.kt` downloads one fixed version and checks its fingerprint.
- Kotlin went from 2.1.21 to 2.3.0. LiteRT-LM stays at 0.19 until the Android
  Gradle plugin is updated.

### The AI in search can look things up
- `search/AiTools.kt` has the lookups (time, sums, battery, calendar, weather,
  news, Wikipedia with Wikidata facts, one web page). They only read. No accounts
  or keys. Tried on the real Gemma 4 model on GitHub's build server.
- `AiWeb` fetches https pages on public addresses only.
- Services used: Open-Meteo, Wikipedia, Wikidata, news feeds from BBC, NPR, NASA,
  Space.com, Notes from Poland, Simple Flying, AVweb, The Verge and CBS Sports,
  and GDELT when no feed has the topic.

### Pulse Bar stands on its own
- Pulse Bar now has the wallpapers, flights, StandBy and the plane spotter.
  `PulseCore.kt` does the background work Kinetic's home screen does.
- `move/`: Kinetic offers its settings, flights and AI model to Pulse Bar
  (`MoveProvider`, only in Kinetic, only for the same signing key, read only, never
  the Vault). Pulse Bar copies them (`MoveIn`).
- Releases are now called "Pulse Bar build N" (tag `pulsebar-N`) and always carry both
  files, since Kinetic is staying.
- The build check fails if Pulse Bar ever contains the Vault.

### Island icons and their motion
- `island/IslandGlyphData.kt` has the outlines, `GlyphMotion.kt` the timing (plain
  maths, tested) and `IslandGlyphs.kt` draws them: handset, padlock, bell, speaker,
  headphones, play and skip.

### Kinetic and Pulse Bar side by side
- `BothApps.kt`: when Pulse Bar is on, Kinetic's service only watches for the secure
  screenshot buttons. It follows Android's list of switched-on services, live.
