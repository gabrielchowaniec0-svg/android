# Pulse Bar

Pulse Bar is the main app: the island, the wallpapers and your flights, on top of
any home screen, including Samsung's One UI Home. It lives in the same GitHub
repository as Kinetic and is built from the same code, as a separate app
(`com.pulsebar.app`) with its own settings and updates.

## What's in it
- Everything in the island: music, calls, timers, directions, deliveries,
  scores, the flashlight, glance (now with weather), quick swipes, flight day,
  rain in minutes, countdowns, one-time codes, the smart clipboard, the drop
  shelf, Island Studio and the mini game.
- Search from the island, with AI answers.
- The living wallpapers and Wallpaper Studio: every style, the reactions (music
  glow, unlock, charging, notifications), the weather and the night sky.
- Flights and boarding passes, with the home and lock screen widget and the
  Quick Settings tile. Plane spotter.
- StandBy, Focus, command chains and shortcuts.
- The status bar, home bar and volume slider.

## What's only in Kinetic
- The home screen, app list, and writing on the home screen with the S Pen.
- The Vault, secure screenshot and secure video. Pulse Bar never has these.

## Moving from Kinetic
1. Update Kinetic to the newest build (Kinetic settings ▸ Updates).
2. Kinetic settings ▸ Pulse Bar ▸ **Move to Pulse Bar** installs it. Tap it
   again to open it.
3. In Pulse Bar: **Move from Kinetic ▸ 1. Bring everything over**. This copies
   settings, the wallpaper's look, Focus, countdowns, flights, boarding passes
   and the AI model (about 3.2 GB of free space while it copies).
4. **Setup:** allow Notification access and turn on **Pulse Bar** in
   Accessibility ("Allow restricted settings" first if it's greyed out).
   Android doesn't let an app pass its permissions on, so Pulse Bar asks for
   location, calendar, contacts and so on when it needs them.
5. **2. Set the wallpaper**, and add the Flights widget again if you use it.
6. Keep Kinetic, or delete it. Before deleting, open the Vault and **Move to
   gallery** everything you want to keep: deleting Kinetic deletes the Vault for good.

Copying can be repeated. It only reads from Kinetic, and only works between apps
signed with the same key.

## Updates
- Pulse Bar checks GitHub every few hours, and the island says when a new build
  is ready. Or: Updates ▸ Check now.
- Each release has `PulseBar-….apk` and, for now, `Kinetic-….apk`.
- From Android Studio: Build ▸ Select Build Variant ▸ `pulsebarRelease`.

## Keeping both
- Both apps get every update. Kinetic stays for its home screen, S Pen writing and
  the Vault.
- While Pulse Bar is on in Accessibility, it has the island, volume buttons, shake,
  face down, StandBy and automatic Focus. Kinetic leaves those to it by itself, and
  takes them back when Pulse Bar is switched off.
- Kinetic's secure screenshot (Volume Up, Up, Down, Down) keeps working, as long as
  Kinetic is on in Accessibility too.
- Each app has its own settings and its own saved flights. "Bring everything over"
  copies Kinetic's again; it doesn't keep them in step.
