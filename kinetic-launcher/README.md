# Pulse Bar and Kinetic

**Pulse Bar** is the main app: the island, living wallpapers and flights, for any home
screen. See [`docs/PULSE_BAR.md`](docs/PULSE_BAR.md), which also covers moving from Kinetic.
Both apps are built from this folder.

## Kinetic Launcher

Custom Android launcher for the Galaxy S25 Ultra in Kotlin, Jetpack Compose and AGSL.

**Open the `kinetic-launcher` folder (the one containing `settings.gradle.kts`) in
Android Studio**, let Gradle sync, then run the **app** configuration on your phone.
Full steps, including USB and Wi‑Fi debugging, are in
[`docs/DEPLOYMENT_GUIDE.md`](docs/DEPLOYMENT_GUIDE.md).

## Modules

| Module | Type | Contents |
|---|---|---|
| `:app` | `com.android.application` | `MainActivity` (MAIN/LAUNCHER + HOME) and the UI: swipeable home pages, app drawer, folders, edit mode, widget picker |
| `:launcher-core` | library | `LauncherGrid` (frozen / editable, half-cell snapping, hold-to-edit), `AppRepository` (real installed apps + icons), `HomeLayoutStore` (pages, folders, widgets — saved), `WidgetHostManager` (real Android widgets), `SystemGestures` (notification shade) |
| `:wallpaper-engine` | library | `FluidWallpaperService` + AGSL shader (`res/raw/fluid_wallpaper.agsl`), wallpaper metadata, manifest entry |
| `:lockscreen-transition` | library | `CinematicUnlock` — icons glide in along flow lines after you unlock with the normal lock screen; `BiometricUnlockBridge` (used to reveal hidden apps) |
| `:security-engine` | library | `StealthCustomizationManager` — app renames and hidden apps, stored in EncryptedSharedPreferences |

## Gestures

| Gesture | Does |
|---|---|
| Swipe left / right | Switch home page |
| Swipe up anywhere | All apps, One UI–style: follows your finger, 4 × 6 pages aligned with the home grid, Search pill, ⋮ menu (Sort A–Z, reset to my phone's layout) |
| Swipe down anywhere | Android notification shade |
| Hold empty wallpaper ~1 s | Edit mode: move/remove items, folders, widgets, pages, wallpaper |
| Tap an app | Opens it, zooming out of the icon (icon bounces when you come back) |
| Hold an app | Quick menu above the icon: the app's shortcuts + App info / Edit home / Remove |
| Edit mode: drag onto an icon | It slides out of the way (swap); hold over its middle to make a folder |
| Edit mode: widget corner handle | Stretch to resize, snaps to cells |
| App list ▸ Search | Apps, maths, Chowaniec pages, contacts, Settings, web |

Dependency graph: `:app` → all four libraries; the libraries don't depend on each other.

## Requirements

- Android Studio with JDK 17+, Android SDK Platform 35
- Device on Android 13+ (`minSdk 33` — AGSL `RuntimeShader` needs API 33)
- Gradle 8.14.3 (via the included wrapper), AGP 8.10.1, Kotlin 2.1.21
