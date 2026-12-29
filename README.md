<p align="center">
  <img src="docs/images/icon.png" width="112" alt="Live Wallpaper Maker icon">
</p>

<h1 align="center">Live Wallpaper Maker</h1>

<p align="center">
  <b>Draw on a photo, and that part comes alive.</b>
</p>

<p align="center">
  A free Android app that turns your own photos, videos and GIFs into live wallpapers.<br>
  Make water flow, a dress wave, a sword burn or petals fall, and set it as your wallpaper.
</p>

<p align="center">
  <a href="https://github.com/R-Dilipkumar/live-wallpaper-maker-android/releases/latest/download/live-wallpaper-maker-android.apk"><img src="https://img.shields.io/github/v/release/R-Dilipkumar/live-wallpaper-maker-android?label=Download%20APK&amp;color=success&amp;style=for-the-badge" alt="Download the APK"></a>
</p>

<p align="center">
  <img src="docs/images/example-swordsman.webp" height="440" alt="A drawn swordsman in the dark. The blue fire around his sword flows while he stands still.">
  <img src="docs/images/example-ink.webp" height="440" alt="An ink drawing of a man with a sword. The huge wave around him rolls while he stands still.">
  <br>
  <sub><b>The picture's own fire and ink flow, the person stays still.</b> That is what the Stream effect does.<br>I animated these two in 2024, before the app existed. <a href="#license">Artwork credits</a></sub>
</p>

<p align="center">
  <b>No account · No ads · No internet permission</b>
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84.svg" alt="Android 10 or newer">
  <a href="https://github.com/R-Dilipkumar/live-wallpaper-maker-android/actions/workflows/tests.yml?query=branch%3Amain"><img src="https://github.com/R-Dilipkumar/live-wallpaper-maker-android/actions/workflows/tests.yml/badge.svg?branch=main&amp;event=push" alt="Tests"></a>
</p>

## Draw effects on a photo

Pick a photo, pick an effect, and draw where it should happen. Every arrow has its own settings and colours.

| Effect | What it does |
|---|---|
| **Stream** | moves the picture's own water, fire, clouds or hair along your line |
| **Lightning** | strikes along your line, or stays and pulses; a short line from a bolt becomes a side bolt |
| **Flame** | burns from a candle to a bonfire, in any colour |
| **Cloth wave** | folds travel through a dress, a cape or a flag, with light and shade |
| **Float** | a person or thing you paint moves up and down, breathes or sways |
| **Petals** | cherry blossom, autumn leaves, snow or fireflies |

| Tool | What it does |
|---|---|
| **Path** | the effect follows the line you draw; hold still at the end to make it straight |
| **Brush** | the effect fills the area you paint and stays inside it |
| **Eraser** | keeps a spot still, like a face or the metal on a coat, and can bring the effect back |
| **Motion** | loop length (2 to 16 seconds), speed, pulse, a soft ending, or arrows taking turns |

- **Colours that fit:** take them from the photo, pick your own, or go from dark ink to a bright glow.
- **Clean loops:** effects run forward and end where they began. The app checks each saved loop for a jump at its seam and tries again if it finds one.
- **Change it later:** open the wallpaper and tap **Change the effects**. Your arrows are still there.

## Also in the app

- **Layers, like a design app:** photos, videos, GIFs, gradients, particles, and text with a live clock or date.
- **Depth:** layers move apart when you tilt the phone or swipe between pages.
- **Scenes:** switch by time of day, unlock, tilt or a timer, with 13 transitions such as a 3D flip and a cube.
- **3D photo:** cuts out the person or pet and lets them float, with the clock behind them.
- **Photo editor:** crop, erase, cut parts out into layers and fill the gap behind them.
- **Share** as a video, a GIF or a file that others can open and edit.

<p align="center">
  <img src="docs/screenshots/editor-aurora.png" width="230" alt="Editor with live preview and layer tools">
  <img src="docs/screenshots/wallpaper-home.png" width="230" alt="A finished live wallpaper on the home screen">
  <img src="docs/screenshots/transition-cube.png" width="230" alt="Cube transition between two scenes">
</p>

Everything in detail: [docs/features.md](docs/features.md).

## Install

1. **[Download the latest APK](https://github.com/R-Dilipkumar/live-wallpaper-maker-android/releases/latest/download/live-wallpaper-maker-android.apk)** on your phone (about 5 MB).
2. Open it. If Android asks, allow installs from your browser or file manager.
3. It updates over older versions and keeps your wallpapers.

## How to use

1. Tap **Choose a photo**.
2. Pick an effect at the bottom, then draw a line or switch to the brush and paint.
3. Turn the ruler to change it. The button with the sliders shows all controls.
4. Tap **Save loop**, then **Apply** and **Set wallpaper**.

For videos, a clock or several scenes, start with **Blank** or one of the templates on the home screen.

## Good to know

- **Battery:** the effects are saved as a video once, so your phone only plays it. The wallpaper stops when you can't see it, and Battery Saver slows it down or pauses it. Nobody has measured yet how much battery it uses.
- **Lock screen:** whether a live wallpaper can show there depends on your phone. Xiaomi phones (HyperOS) usually keep their own.
- **Lightning flashes.** Several strong bolts are kept to at most three big flashes a second, but turn "How often" and "Flash" down if flashing light bothers you.
- **A photo with strong grain** can take longer to save, and the app may smooth its finest grain so the loop doesn't flicker.
- **Wallpapers saved in 1.4.0 don't open in older versions.**
- **Tested:** the effects were tested on an Android 16 emulator and tried on one phone (POCO X7 Pro). Other phones: please [tell me](https://github.com/R-Dilipkumar/live-wallpaper-maker-android/issues/new/choose) how it goes.

## Privacy

- Your photos, videos and wallpapers stay in the app's private folder on your phone. They only leave it when you share them.
- Since 1.4.0 the app has no internet permission. Google's ML Kit adds one to send usage statistics to Google; the app removes it, together with ML Kit's uploader. Versions up to 1.3.0 still contain both.
- The 3D photo cut-out runs inside **Google Play services**, a separate app on your phone. It downloads the cut-out model from Google, and Google may collect its own diagnostics there ([Google's ML Kit data page](https://developers.google.com/ml-kit/android-data-disclosure)). If you never use 3D photo, Make 3D or Auto select, it isn't involved.

## Want another effect?

[Open an issue](https://github.com/R-Dilipkumar/live-wallpaper-maker-android/issues/new/choose) and say what should move, with a link to an example if you have one. Nine more effects are already written and waiting in [tools/effects](tools/effects/README.md): rain, aura, smoke, sparks and more. Something broken? The same page has a form for that.

## Build from source

Needs the Android SDK and JDK 17.

```bash
git clone https://github.com/R-Dilipkumar/live-wallpaper-maker-android.git
cd live-wallpaper-maker-android
./gradlew installDebug
```

- `./gradlew testDebugUnitTest` runs the tests that need no phone. GitHub runs them on every push.
- `./gradlew :engine:connectedDebugAndroidTest` runs the rest. Use an emulator: it removes the app afterwards.
- How it is built and how to add an effect: [docs/architecture.md](docs/architecture.md).
- Release builds are signed when a `keystore.properties` file is present (not in git). Without it they build unsigned.

## License

[MIT](LICENSE) © 2026 Dilipkumar R

**The two moving pictures at the top are not covered by the MIT license.** I animated them in 2024, before this app existed. The artwork belongs to its artists: the ink drawing carries the Xiaohongshu number 4214841110; the swordsman is fan art of Zoro from One Piece, and I don't know the artist's name yet. If one of them is yours, [tell me](https://github.com/R-Dilipkumar/live-wallpaper-maker-android/issues/new/choose) and I'll add your name or take it down.

The noise in some effects is [psrdnoise2](https://github.com/stegu/psrdnoise) by Stefan Gustavson and Ian McEwan (MIT), and their random numbers come from [Hash without Sine](https://www.shadertoy.com/view/4djSRW) by Dave Hoskins (MIT).
