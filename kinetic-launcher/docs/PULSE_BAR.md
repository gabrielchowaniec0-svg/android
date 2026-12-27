# Pulse Bar

Pulse Bar is Kinetic's island as its own app. It works with any home screen,
including Samsung's One UI Home. It's built from the same code as Kinetic, so
every island fix and feature reaches both apps.

## What's in it
- Everything in the island: music, calls, timers, directions, deliveries,
  scores, the flashlight, glance, quick swipes, flight day, rain in minutes,
  countdowns, one-time codes, the smart clipboard, the drop shelf, Island
  Studio and the mini game.
- Search from the island, with AI answers (its own 2.6 GB model download; without the Vault, home screen and wallpaper commands).
- Kinetic's status bar, home bar and volume slider.
- Focus (the island shows which one is on).

## What's not in it
- Kinetic's home screen, app list, widgets and S Pen writing.
- The Vault, secure screenshot and secure video.
- The living wallpaper and StandBy.
- Weather in the glance comes from Kinetic's wallpaper, so Pulse Bar's glance
  has no weather yet.

## Installing
- Every update on GitHub now carries two files: `Kinetic-….apk` and
  `PulseBar-….apk`. Each app's Updates screen picks its own.
- From Android Studio: Build ▸ Select Build Variant ▸ `pulsebarRelease`
  (or `kineticRelease` for the launcher).
- Pulse Bar is a separate app (`com.pulsebar.app`) with its own settings, so
  both can be installed at once.

## Turning it on
1. Open Pulse Bar. It opens on its settings.
2. Setup ▸ Notification access, and Setup ▸ Dynamic Island (turn on
   **Pulse Bar** in Accessibility; "Allow restricted settings" first if it's
   greyed out).
3. When Pulse Bar's island is on, Kinetic's own island stays off, so there are
   never two. Switch Kinetic's island off and on once (or restart the phone)
   after turning Pulse Bar on.
