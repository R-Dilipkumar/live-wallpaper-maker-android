# How the app is built

Two modules. `engine` draws and saves everything and knows nothing about the screens. `app` is what you see and tap.

| Part | Job |
|---|---|
| `app/ui/effects` | drawing on a photo: gestures, dock, live preview |
| `app/ui/editor`, `app/ui/photo` | layers, scenes and transitions; the photo editor |
| `app/data` | saved projects, importing media, the 3D photo |
| `app/wallpaper` | the wallpaper service, in a process of its own |
| `engine/effects` | paths, painted areas, eraser, motion, drawing the effects, saving the loop |
| `engine/creator` | video loops, the video encoder, GIFs, export |
| `engine/render`, `engine/gl` | drawing the wallpaper, OpenGL helpers |
| `engine/model` | everything that is saved, as JSON |
| `tools/effects` | the sources of the effect shaders, and a studio to try them in a browser |

## From a drawing to a wallpaper

```mermaid
flowchart LR
  A[Photo] --> C[EffectRenderer]
  B[Arrows, painted areas, eraser, motion] --> C
  C --> D[Live preview]
  C --> E[EffectLoopMaker]
  E -->|60 pictures a second| F[Video encoder]
  F --> G{Jump at the seam?}
  G -->|yes| E
  G -->|no| H[MP4, a normal video layer]
  H --> I[Wallpaper service]
```

The drawing is saved next to the video, so it can be changed later. The wallpaper only plays the finished video: drawing the effects live would keep the graphics chip busy all the time.

`EffectRenderer` works in four steps: all bends go into one map, the photo is read once through it, all light goes into a second map, and both are joined. Each effect is a shader program of its own, so one that a phone refuses switches off one effect and not the screen.

## Rules that must hold

- **Whole rounds only.** Everything an effect does happens a whole number of times per loop, at every length and speed. `Motion.kt` works out the rounds. Noise repeats after 2, 4, 8 or 16 steps.
- **The saved file is checked, not only the drawing.** Encoders lose fine grain during a loop and get it back at its start. `EffectLoopMaker` measures the jump and tries again with less grain and a finer quality.
- **Nothing is drawn while the wallpaper is hidden.** After 10 seconds it puts up its first picture and frees the video decoder, so coming back starts from what is already on screen.
- **At most three big flashes a second,** also with several bolts and every setting at its highest.
- **No picture or project is ever deleted because something else can't be read.**
- Graphics maps are half-float (RGBA16F), and a value used by both shaders of a program has the same precision in both. Some Mali chips refuse anything else.

## Adding an effect

1. Copy a `.glsl` file in `tools/effects`. Its first line is JSON: name, dials, styles and colours. The screen builds its controls from it.
2. Write two functions: `<id>_warp` bends the picture, `<id>_paint` puts light or colour on it. Either may do nothing.
3. Run `python run.py <id>`. It draws the effect at every dial's lowest and highest and fails if the loop or the border breaks.
4. Add the id to `APP` in `run.py`, then run `python run.py app` and `python check_studio.py`.
5. Add the id to the list in `ArrowPathsTest`, and run the unit tests and the device tests.
