// Called by "python run.py app": writes every complete shader, the dial lists and the noise licence for the Android app.
const fs = require('fs'), path = require('path'), { effects, noise, out } = JSON.parse(fs.readFileSync(0, 'utf8'));
const E = new Function(fs.readFileSync(path.join(__dirname, 'engine.js'), 'utf8') + ';return { sources, VS, BASE_FS, JOIN_FS, SCREEN_FS, SHAPE };')();
const lines = noise.split('\n'), code = lines.findIndex(l => l.startsWith('float psrdnoise')), bare = '// psrdnoise2, MIT, see psrdnoise2-licence.txt\n' + lines.slice(code).join('\n');
for (const f of fs.readdirSync(out)) if (/\.(vert|frag)$/.test(f)) fs.unlinkSync(path.join(out, f));
const put = (n, s) => fs.writeFileSync(path.join(out, n), s);
put('quad.vert', E.VS); put('base.frag', E.BASE_FS); put('join.frag', E.JOIN_FS); put('screen.frag', E.SCREEN_FS);
let n = 0; const list = effects.map(e => { const s = E.sources({ ...e, src: e.src.slice(e.src.indexOf('\n') + 1) }, bare); for (const k of ['warp', 'paint']) if (s[k]) { put(`${e.id}_${k}.frag`, s[k]); n++; } return { ...e.meta, bends: !!s.warp, paints: !!s.paint, shape: { ...E.SHAPE, ...(e.meta.shape || {}) } }; });
put('effects.json', JSON.stringify(list, null, 1)); put('psrdnoise2-licence.txt', lines.slice(0, 27).join('\n'));
console.log(`app: ${list.length} effects, ${n} shaders -> ${out}`);
