# Everything the app can do

The [README](../README.md) shows the main thing: drawing effects on a photo. This is the full list of the rest.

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
- Undo/redo, autosave, and Material You colours that follow your wallpaper. The APK is about 5 MB.
- **Private:** no account, no ads, no tracking, and your media stays on the phone. See [Privacy](../README.md#privacy).

<p align="center">
  <img src="screenshots/editor-effects.png" width="230" alt="Effects panel with one-tap looks">
  <img src="screenshots/import-sheet.png" width="230" alt="Trim, loop and smoothing options when adding a video">
  <img src="screenshots/crop.png" width="230" alt="Cropping a video by dragging its corners">
  <img src="screenshots/tap-ripple.png" width="230" alt="Water ripple after tapping the lock-screen scene">
  <img src="screenshots/photo-card-sticker.png" width="230" alt="Floating 3D photo card with an animated sticker">
  <img src="screenshots/export-sheet.png" width="230" alt="Share as video or GIF">
</p>

<p align="center"><sub>The clip in the loop and crop pictures is from <a href="https://peach.blender.org/">Big Buck Bunny</a>, © Blender Foundation, <a href="https://creativecommons.org/licenses/by/3.0/">CC BY 3.0</a>. The ripple and photo card pictures are from version 1.1.</sub></p>

## Good to know

- **Swipe parallax, double-tap and tap effects** depend on your launcher. Some launchers don't report home-screen swipes or taps.
- **Moving parts** ("Bring a photo to life") are painted on the picture as it is now; if you crop or turn the photo afterwards, paint them again.
- **Photo editor:** photos are edited at up to 2560 px. Each new layer is a full-size see-through picture, so many parts in one scene use more memory. The Auto picker needs Google Play services, like the 3D photo.
- **3D photo cut-out** uses Google's on-phone ML Kit (a beta version) through Google Play services. The first time, Play services downloads a small model. Without Play services you get the floating 3D card instead.
- Keep to **2 videos per scene**. More can be too much for some phones' video decoders.
- Clips can be up to **60 seconds** (forward and back up to 15 seconds). Videos play **without sound**.
- **Transparent GIFs** become animated stickers (up to 120 frames; longer ones keep every few frames at the same speed). Turn that off to use them as full-screen clips.
- **Exports** are saved to Movies (video) or Pictures (GIF) in a "Live Wallpaper Maker" folder.
- **HDR videos** are converted to normal colours. If a phone can't decode a video format at all, the app says so instead of failing silently.
- Scenes whose media slots are still empty are skipped by the wallpaper.
