# Effects: sources and studio

The app's effect shaders in `engine/src/main/assets/effects/` are written from the files here. Change an effect here, never there.

| File | What it is |
|---|---|
| `<id>.glsl` | one effect: a line of JSON (name, dials, styles, colours), then its shader code |
| `engine.js` | paths, brush areas, eraser, motion and drawing for the browser; also the shared shader parts the app uses |
| `studio.src.html` | the studio: the same effects and tools in a browser |
| `run.py` | builds the studio, writes the app's files, tests one effect |
| `check_studio.py`, `check_all.sh` | tests for the whole studio and for every effect |

## Commands

Needs Python 3, Node and Microsoft Edge (its path is at the top of `run.py`).

```bash
python run.py studio     # writes studio.html, open it in a browser
python run.py app        # writes the shaders and effects.json into the app
python run.py flame      # tests one effect at every dial's lowest and highest
python check_studio.py   # saves loops, checks seams, flashes, eraser and brush, and redraws the app's thumbnails
```

Fifteen effects are here. The app shows the ones listed in `APP` in `run.py`. To add one, see [docs/architecture.md](../../docs/architecture.md#adding-an-effect).

## Credits

- Noise: [psrdnoise2](https://github.com/stegu/psrdnoise) by Stefan Gustavson and Ian McEwan, MIT, licence text in the file.
- Hash: [Hash without Sine](https://www.shadertoy.com/view/4djSRW) by Dave Hoskins, MIT.
- `test-picture.jpg` is from [Big Buck Bunny](https://peach.blender.org/), © Blender Foundation, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
