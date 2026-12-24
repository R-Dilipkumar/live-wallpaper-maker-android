<p align="center">
  <img src="docs/images/icon.png" width="128" alt="Live Wallpaper Maker icon">
</p>

<h1 align="center">Live Wallpaper Maker</h1>

<p align="center">
  <b>Make your own live wallpaper on Android.</b> Stack videos, GIFs, photos, gradients, particles and text,
  make them move when you tilt or swipe, and switch between scenes with 3D transitions.<br>
  The wallpaper only draws while you can see it.
</p>

<p align="center">
  <a href="https://github.com/R-Dilipkumar/live-wallpaper-maker-android/releases/latest"><img src="https://img.shields.io/github/v/release/R-Dilipkumar/live-wallpaper-maker-android?label=release" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/platform-Android%2010%2B-3DDC84.svg" alt="Platform: Android 10+">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg" alt="Kotlin + Jetpack Compose">
  <img src="https://img.shields.io/badge/OpenGL%20ES-3.0-5586A4.svg" alt="OpenGL ES 3.0">
</p>

<p align="center">
  <img src="docs/screenshots/app-home.png" width="230" alt="Home screen: templates and your wallpapers">
  <img src="docs/screenshots/editor-aurora.png" width="230" alt="Editor with live preview and layer tools">
  <img src="docs/screenshots/wallpaper-home.png" width="230" alt="A finished live wallpaper on the home screen">
</p>

## Features

**In the code, not in the 1.3.0 download yet:** a **forward and back** loop that slows down before each turn, **60 fps with new in-between frames** made by following the movement in the video, videos shown whole by default (nothing cut off), a colour temperature filter, free crop, and separate width and height. Videos play more evenly, and still pictures with film grain no longer keep redrawing. Sturdier too: a damaged project no longer costs you its photos and videos, a stuck video starts again by itself, and exports are checked before the app says "Saved".

**New in 1.3:** bring a still picture to life: paint a part and make it flow, sway, shimmer, glow or twinkle (a sword's aura, wind chimes, stars), or add shooting stars, rising embers or falling petals over it. Tilt the phone to switch between scenes like a hologram card, and make layers react to tilt, page swipes or the time of day. Parallax no longer has to zoom your picture ("Keep size"). The live preview can be made smaller, bigger or full screen, and shows what you're changing as you change it. Settings start with the main options; "All options" shows the rest. A battery mode (Battery saver, Balanced, Smooth). Smoother, quicker tilt, and no more empty copies when you open a template and go back.

**New in 1.2:** a photo editor. Crop and turn a photo, erase parts, pick parts out into their own layers (the person, a monster, and what's left becomes the background), tidy the edges, and fill gaps. The new layers get depth automatically, so a flat picture turns 3D. Cut-outs can have an outline, a glow or a shadow that slides as you tilt. Every option has a (?) that explains it. Also fixes the wallpaper not drawing on some phones (Mali GPUs) and small GIFs failing to import.

**New in 1.1:** one-tap 3D photos, tap effects, separate lock-screen and home-screen scenes, motion photos, animated stickers, shapes, your own fonts, colours that follow the day, and sharing your wallpaper as a video or GIF.

- **One-tap 3D photo.** Pick a photo with a person, pet or object in it: the app cuts it out on your phone, fills in the background behind it, and makes them float, with the clock tucked *behind* them. If a phone can't do the cut-out, it makes a floating 3D photo card instead.
- **Bring a photo to life.** Paint the part that should move and choose Flowing (aura, smoke, water), Swaying (chimes, leaves), Shimmering (heat, magic), Glowing or Twinkling (stars). Add shooting stars, embers, petals, snow, rain, fireflies or bokeh over the whole picture, or a slow zoom.
- **Tilt to switch scenes.** Upright shows one wallpaper, a small tilt another, more tilt another, with a fade, wipe, dissolve, 3D flip or cube between them.
- **Reactions (sandbox).** "When I tilt / swipe pages / the time changes, change this layer's opacity, size, turn, position, blur or colour". Mix as many as you like.
- **Live preview you can work in.** Resize it, go full screen, and keep moving layers while it plays. A small label shows what you're changing.
- **Photo editor.** Crop, turn and mirror; erase and restore with a brush (with a magnifier while you paint); magic erase a plain background; choose parts with a brush, lasso, magic wand, or Auto (finds people, animals and things on your phone); turn a chosen part into its own layer and fill the gap it leaves; soften, grow or shrink edges, snap them to the picture, and clean dark or light halos. Everything can be undone, and photos can be edited again later from the original.
- **Make 3D from any photo layer.** One tap (also after cropping): the people, animals and things in the photo each get their own layer with depth, and the background behind them is filled in. In the editor it's **New layers → Split automatically**.
- **Cut-out effects.** A sticker outline or soft glow around see-through layers, and a shadow that moves the other way when you tilt the phone.
- **Help on every option.** Tap the (?) next to any setting to see what it does.
- **Layers, like a design app.** Mix photos, videos, GIFs, gradients, particles (snow, rain, bokeh, stars, fireflies, bubbles) and text with a live clock or date. Drag, pinch and twist layers right in the preview.
- **Depth you can feel.** Give each layer its own **tilt** and **swipe** depth for a 3D parallax effect, using the phone's motion sensor and the home-screen pages.
- **Animation.** Ready-made moves (Ken Burns, float, pulse, sway, spin, breathe, drift) or your own **keyframes** for position, size, turn and opacity.
- **Looks and effects.** Brightness, contrast, saturation, hue, tint, blur, vignette, film grain, pixelate, colour split and wave, plus one-tap looks (Cinematic, Vintage, Dreamy, Noir, Glitch, Neon, and more).
- **Scenes and transitions.** Several scenes per wallpaper, with 13 transitions between them: crossfade, fade to colour, slide, push, zoom in/out, **3D flip**, **cube**, circle, wipe, dissolve and blur.
- **Scenes switch on their own:** on a timer, when you unlock, when you double-tap the home screen, by time of day (a day scene and a night scene), while charging, or when the battery is low. An **unlock intro** can play a short clip each time you unlock.
- **Lock screen and home screen can differ:** a big clock on the lock screen, calm colours at home.
- **Tap effects:** tap an empty spot on the home screen for a water ripple, sparkles or a glow.
- **Colours that follow the day:** warm mornings, golden evenings, cool blue nights.
- **Shapes:** cut any layer into a circle, rounded box, heart or star, or fade its edges.
- **Particles that fall with gravity** when you tilt the phone.
- **Motion photos come alive:** Pixel and Samsung motion photos become looping live layers.
- **Animated stickers:** transparent GIFs stay transparent and keep moving over your other layers.
- **Text extras:** outlines, your own font files, battery level, a new short quote each day, and countdowns to a date.
- **Seamless video loops.** Videos and GIFs are trimmed and turned into a loop when you add them: crossfade, zoom dissolve, fade to black, or **forward and back** (1-2-3-4-5-4-3-2-1), which slows down before each turn. "Smooth between frames" blends extra frames in between.
- **Size it your way.** Fill the screen, show all of it, or squash it to fit; crop a video freely or to a shape; and change width and height separately.
- **13 templates** to start from. Six of them (Snowy night, Lock & home, Aurora, Rainy evening, Fireflies, Blank) need no media at all.
- **Share your creations** as a video or GIF to post anywhere, or as a `.lwm` file that anyone with the app can open and edit.
- Undo/redo, autosave, and Material You colours that follow your wallpaper. The APK is about 4 MB.
- **Private:** no account, no ads, no tracking, and your media stays on the phone. See [Privacy](#privacy).

<p align="center">
  <img src="docs/screenshots/editor-effects.png" width="230" alt="Effects panel with one-tap looks">
  <img src="docs/screenshots/import-sheet.png" width="230" alt="Trim, loop and smoothing options when adding a video">
  <img src="docs/screenshots/crop.png" width="230" alt="Cropping a video by dragging its corners">
  <img src="docs/screenshots/transition-cube.png" width="300" alt="Cube transition between two scenes">
</p>

<p align="center">
  <img src="docs/screenshots/tap-ripple.png" width="230" alt="Water ripple after tapping the lock-screen scene">
  <img src="docs/screenshots/photo-card-sticker.png" width="230" alt="Floating 3D photo card with an animated sticker">
  <img src="docs/screenshots/export-sheet.png" width="230" alt="Share as video or GIF">
</p>

<p align="center"><sub>The clip in the loop and crop pictures is from <a href="https://peach.blender.org/">Big Buck Bunny</a>, © Blender Foundation, <a href="https://creativecommons.org/licenses/by/3.0/">CC BY 3.0</a>. The cube, ripple and photo card pictures are from version 1.1.</sub></p>

## Download

**[Download the latest APK](https://github.com/R-Dilipkumar/live-wallpaper-maker-android/releases/latest/download/live-wallpaper-maker-android.apk)**. Or see all [releases](https://github.com/R-Dilipkumar/live-wallpaper-maker-android/releases).

1. Download the APK on your phone.
2. Open it. If Android asks, allow installs from your browser or file manager.
3. Open **Live Wallpaper Maker**, pick a template, and tap **Apply**.

## How to use

1. **Pick a template** (or Blank). Templates with "media" slots show a **+** where your photo or video goes.
2. **Layers tab:** add photos, GIFs, videos, gradients, particles or text. Top of the list is the front.
3. **Edit / Effects / Motion tabs:** change the selected layer. You can also drag, pinch and twist it in the preview.
4. **Scenes tab:** add scenes, choose how each one comes in, and when they switch.
5. Use the controls under the preview: pause, **Swipe** (acts like swiping home-screen pages) and **Tilt** (phone tilt on or off). Tap **Play as wallpaper** on the preview to try timers, intros, time of day and tap effects (tap the preview); while it plays, **Lock** / **Unlock** and **Double-tap** test those events and **Stop** goes back to editing.
6. **Share** (top bar): make a video or GIF of the current scene.
7. Tap **Apply**. The first time, Android shows its wallpaper screen: tap **Set wallpaper**. After that, Apply updates the wallpaper straight away.

## How it works

- When you add a video or GIF, the app trims it, resizes it to fit your screen and bakes the loop transition into a short MP4, using the GPU and the phone's video encoder. The heavy work happens once, here.
- The wallpaper then plays those MP4s with the phone's hardware video decoder and draws the layers with OpenGL ES. Most effects are part of drawing a layer; blur, water ripples and transitions are drawn to an extra buffer first. It runs in its own process, apart from the editor.
- **3D photos:** ML Kit finds the subject's outline on the phone; the gap behind it is filled from the surrounding colours, and the subject is placed on its own layer that moves more when you tilt.
- **Exports** draw the scene with the same code as the wallpaper, frame by frame, straight into the phone's video encoder (or a GIF with a shared colour palette and steady dithering, so it doesn't shimmer).
- It draws only while visible, and sleeps between frames. A still scene draws one frame and then only again when something changes. When it's hidden or the screen is off it stops drawing, and after 10 seconds hidden it frees its video decoders. Battery Saver slows it down or pauses it (your choice), and it slows down if the phone gets hot.

## Good to know

- **Swipe parallax, double-tap and tap effects** depend on your launcher. Some launchers don't report home-screen swipes or taps.
- **Lock screen:** Android asks where to use the wallpaper. Whether a live wallpaper can show on the lock screen depends on your phone; lock-screen-only scenes need that. Xiaomi phones (HyperOS) usually keep their own lock-screen wallpaper, so there it may show on the home screen only.
- **Battery:** the app is built to do little (see [How it works](#how-it-works)), but nobody has measured how much battery it uses yet. Moving scenes, videos and 60 fps use more than still ones. A still scene that reacts to tilt keeps the motion sensor on while you can see it. In Battery saver the wallpaper runs at 30 frames a second (up to 40 while you tilt or swipe), and animations rest when the phone has been still for 20 seconds.
- **Moving parts** are painted on the picture as it is now; if you crop or turn the photo afterwards, paint them again.
- **Photo editor:** photos are edited at up to 2560 px. Each new layer is a full-size see-through picture, so many parts in one scene use more memory. The Auto picker needs Google Play services, like the 3D photo.
- **3D photo cut-out** uses Google's on-phone ML Kit (a beta version) through Google Play services. The first time, Play services downloads a small model. Without Play services you get the floating 3D card instead.
- **If something can't be read** (a damaged project, a missing video), the app says so and keeps your files. A damaged wallpaper stays in the list until you delete it.
- Keep to **2 videos per scene**. More can be too much for some phones' video decoders.
- Clips can be up to **60 seconds** (forward and back up to 15 seconds). Videos play **without sound**.
- **Transparent GIFs** become animated stickers (up to 120 frames; longer ones keep every few frames at the same speed). Turn that off to use them as full-screen clips.
- **Exports** are saved to Movies (video) or Pictures (GIF) in a "Live Wallpaper Maker" folder.
- **HDR videos** are converted to normal colours. If a phone can't decode a video format at all, the app says so instead of failing silently.
- Scenes whose media slots are still empty are skipped by the wallpaper.

## Privacy

- Your photos, videos and wallpapers stay in the app's private folder on the phone. There is no account, no ads and no tracking in the app.
- **Versions after 1.3.0 have no internet permission.** Google's ML Kit adds one to send usage statistics to Google; the app now removes it, together with ML Kit's uploader. The 1.3.0 download and older ones still contain both.
- The 3D photo cut-out runs inside **Google Play services**, a separate app on your phone. It downloads the cut-out model from Google, and Google may collect its own diagnostics there ([Google's ML Kit data page](https://developers.google.com/ml-kit/android-data-disclosure)). If you never use 3D photo, Make 3D or Auto select, it isn't involved.
- Files leave the phone only when you share them yourself.

## Build from source

Needs Android Studio (or the Android SDK) and JDK 17.

```bash
git clone https://github.com/R-Dilipkumar/live-wallpaper-maker-android.git
cd live-wallpaper-maker-android
./gradlew installDebug
```

Tests: `./gradlew testDebugUnitTest` (JVM) and `./gradlew :engine:connectedDebugAndroidTest` (on an emulator, because it uninstalls the app afterwards: video baking, seamless loops, rotation, HDR fallback, rendering, transitions, intros, recovery after decoder errors). GitHub runs the JVM tests on every push.

Project layout:

- `engine/`: the wallpaper engine (scene rules, frame timing, OpenGL drawing, video/GIF/image sources, tilt sensor) and the clip baker. Only platform APIs plus a small JSON library.
- `app/`: the editor (Jetpack Compose), media import (incl. 3D photo cut-out with ML Kit), project storage and the `WallpaperService`.

Release builds are signed when a `keystore.properties` file is present (not in git). Without it they build unsigned.

## License

[MIT](LICENSE) © 2026 Dilipkumar R
