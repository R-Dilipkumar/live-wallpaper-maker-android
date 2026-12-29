// Shared by bench.html and studio.html: draws arrow-driven effects over one picture.
const N_PTS = 25, END = N_PTS - 1, MID = END / 2, QTR = END / 4; // points along a path, and the places the grips use
const VS = `#version 300 es
layout(location=0) in vec2 q; uniform vec4 uBox; uniform vec2 uDim; uniform float uFlip; out vec2 vP;
void main(){ vP=mix(uBox.xy,uBox.zw,q); vec2 c=vP/uDim*2.-1.; c.y*=uFlip; gl_Position=vec4(c,0.,1.); }`;
const HEAD = `#version 300 es
precision highp float; precision highp int; precision highp sampler2D;
in vec2 vP; out vec4 oC;
uniform sampler2D uPic, uSub, uAux; uniform vec2 uDim; uniform float uHasSub;
uniform float uT, uAspect; uniform float uCrowd; /* separate arrows of this effect */ uniform vec2 uPace; // x: quick rounds in one round of uT, y: seconds one round takes
const float TAU=6.2831853;
vec3 picture(vec2 p){ return textureLod(uPic,p/uDim,0.).rgb; }
uniform float uGain, uBehind, uTone; // tone: -1 darkens the picture like ink, 0 is the effect's own light, 1 glows
uniform sampler2D uErase; uniform float uHasErase; // red: distance to the erased part, green: how much of the effect stays
vec2 erased(vec2 p){ return uHasErase>.5 ? textureLod(uErase,p/uDim,0.).rg : vec2(1000.,1.); }
// Nothing moves inside the erased part, and nothing next to it is moved so far that it would drag the erased part along
vec2 spare(vec2 p, vec2 s){ vec2 e=erased(p); return e.x<=0. ? vec2(0.) : s*e.y*e.x/(e.x+length(s)+1e-6); }
float subject(vec2 p){ return uHasSub>.5 ? textureLod(uSub,p/uDim,0.).r : 1000.; }
// Covers the photo with a new colour, sending only the difference, so crossing arrows don't get brighter
vec4 repaint(vec3 pic, vec3 want){ vec3 loss=1.-want/max(pic,1e-3); float dim=clamp(max(loss.r,max(loss.g,loss.b)),0.,1.); vec3 base=pic*(1.-dim); return vec4(max(want-base,0.)/max(1.-base,1e-3),dim); }
`;
// hash: Dave Hoskins, "Hash without Sine", MIT
const HASH = `float hash(float n){ n=fract(n*.1031); n*=n+33.33; n*=n+n; return fract(n); }\n`;
const PATH = `
struct Path { float along, across, t, len, width, seed; vec2 dir, root, tip; float dial[8]; vec3 core; vec3 mid; vec3 edge; };
uniform vec4 uPts[${N_PTS}]; uniform vec2 uTan[${N_PTS}]; uniform vec4 uArrow; /* len, width, seed, reach */ uniform float uDial[8]; uniform float uFat; uniform vec3 uCol[3];
float uDist;
Path makePath(vec2 p){
  Path a; a.len=uArrow.x; a.width=uArrow.y; a.seed=uArrow.z; a.root=uPts[0].xy; a.tip=uPts[${N_PTS - 1}].xy;
  for(int i=0;i<8;i++) a.dial[i]=uDial[i]; a.core=uCol[0]; a.mid=uCol[1]; a.edge=uCol[2];
  float best=1e9; a.along=0.; a.across=0.; a.dir=uTan[0];
  for(int i=0;i<${N_PTS - 1};i++){
    vec2 s=uPts[i].xy, e=uPts[i+1].xy-s, w=p-s; float l2=max(dot(e,e),1e-12), k=dot(w,e)/l2, c=clamp(k,0.,1.);
    vec2 r=w-e*c; float d=dot(r,r);
    if(d<best){ best=d; vec2 n=vec2(-e.y,e.x); float sg=dot(w,n)<0.?-1.:1.;
      bool past=(i==0&&k<0.)||(i==${N_PTS - 2}&&k>1.);
      a.along=mix(uPts[i].z,uPts[i+1].z,past?k:c); a.across=past?dot(w,n)/sqrt(l2):sg*sqrt(d);
      a.dir=normalize(mix(uTan[i],uTan[i+1],c)); }
  }
  uDist=sqrt(best);
  if(a.along>=0.&&a.along<=a.len){ // round the corners: slices between the smooth tangents instead of straight pieces
    float near=max(best*1.7,1e-10);
    for(int i=0;i<${N_PTS - 1};i++){
      vec2 s=uPts[i].xy, e=uPts[i+1].xy; float g0=dot(p-s,uTan[i]), g1=dot(p-e,uTan[i+1]);
      if(g0<0.||g1>0.) continue;
      float k=g0/max(g0-g1,1e-9); vec2 r=p-mix(s,e,k), T=normalize(mix(uTan[i],uTan[i+1],k)); float d=dot(r,r);
      if(d<near){ near=d; a.along=mix(uPts[i].z,uPts[i+1].z,k); a.across=(dot(r,vec2(-T.y,T.x))<0.?-1.:1.)*sqrt(d); a.dir=T; }
    }
  }
  a.across/=uFat; a.t=a.along/a.len; return a;
}
`;
// How a painted pixel is finished: strength, eraser, "behind the person"
const FINISH = `vec3 lit(vec2 p){ return picture(p)*min(1.,1.+uTone); } // a dark effect casts no light on the picture around it
vec4 toned(vec4 c){ c=clamp(c,0.,1.); if(uTone<0.){ float m=max(c.r,max(c.g,c.b)), body=smoothstep(.35,.8,m); c.a=max(c.a,body*-uTone); c.rgb*=mix(1.,.14*body,-uTone); /* only the body turns to ink, its faint glow just goes */ } else c.rgb=min(c.rgb*(1.+1.3*uTone),1.); return c; }
vec4 tonedPlace(vec4 c, vec3 pic, float here){ c=clamp(c,0.,1.); if(uTone<0.){ float q=1.+.6*uTone*here; c.a=1.-(1.-c.a)*q; c.rgb*=q; } else c.rgb+=(1.-c.rgb)*pic*.7*uTone*here; return c; }
vec4 finish(vec4 c, vec2 p){ c*=uGain*erased(p).y; if(uBehind>.5) c*=smoothstep(-.002,.004,subject(p)); return clamp(c,0.,1.); }\n`;
const cut = id => ({
  warp: `void main(){ Path a=makePath(vP); if(uDist>uArrow.w){ oC=vec4(0.); return; } oC=vec4(spare(vP,${id}_warp(vP,a)*uGain),0.,0.); }`,
  paint: FINISH + `void main(){ Path a=makePath(vP); if(uDist>uArrow.w){ oC=vec4(0.); return; } oC=finish(toned(${id}_paint(vP,a,LIT(vP))),vP); }`,
});
// A field: all arrows of one effect together make one smooth direction, so many arrows act as one moving surface.
// Arrows with other settings are drawn on their own and mixed by [share], how much of a place belongs to them.
// Idea: a dense motion map from sparse arrows by exponential weights (Mahapatra and Kulkarni, CVPR 2022). Own code.
const MAX_E = 32;
const FIELD = `
struct Field { vec2 dir; float phase, cover, amount, size, side, share; float dial[8]; vec3 core; vec3 mid; vec3 edge; };
uniform vec4 uE0[${MAX_E}], uE1[${MAX_E}]; uniform float uMine[${MAX_E}]; uniform int uECount; uniform float uSize; uniform float uDial[8]; uniform vec3 uCol[3];
Field makeField(vec2 p){
  Field f; for(int i=0;i<8;i++) f.dial[i]=uDial[i]; f.core=uCol[0]; f.mid=uCol[1]; f.edge=uCol[2]; f.size=uSize;
  float total=1e-6, open=1.; vec2 dir=vec2(0.); float ph=0., am=0., side=0., mine=0.;
  for(int i=0;i<${MAX_E};i++){ if(i>=uECount) break;
    vec2 e=uE0[i].zw-uE0[i].xy, w=p-uE0[i].xy; float len=max(length(e),1e-5); vec2 d=e/len; float s=dot(w,d), r=uE1[i].y;
    vec2 off=w-d*clamp(s,0.,len); float u=dot(off,off)/(r*r); if(u>=1.) continue;
    float k=(1.-u); k*=k; float g=k*exp(-3.*u)+1e-5*k;
    dir+=g*d; ph+=g*(s+uE1[i].x); am+=g*abs(uE1[i].z); side+=g*uE1[i].w; mine+=g*uMine[i]; total+=g; open*=1.-k; }
  f.cover=1.-open; f.phase=ph/total; f.amount=am/total; f.side=side/total; f.share=mine/total; float m=length(dir)/total; f.dir=normalize(dir+vec2(1e-6,0.)); f.cover*=smoothstep(.0,.5,m); return f;
}
`;
const cutField = id => ({
  warp: `void main(){ Field f=makeField(vP); if(f.cover<=0.||f.share<=0.){ oC=vec4(0.); return; } oC=vec4(spare(vP,${id}_warp(vP,f)*f.share*uGain),0.,0.); }`,
  paint: FINISH + `void main(){ Field f=makeField(vP); if(f.cover<=0.||f.share<=0.){ oC=vec4(0.); return; } vec3 pic=picture(vP); oC=finish(tonedPlace(${id}_paint(vP,f,pic),pic,smoothstep(.05,.7,f.cover)),vP)*f.share; }`,
});
const BASE_FS = HEAD + `void main(){ oC=vec4(picture(vP+texelFetch(uAux,ivec2(gl_FragCoord.xy),0).xy),1.); }`;
const SCREEN_FS = HEAD + `void main(){ oC=textureLod(uAux,vP/uDim,0.); }`;
const JOIN_FS = HEAD + `
void main(){ vec4 e=textureLod(uAux,vP/uDim,0.); vec3 b=picture(vP);
  vec3 c=1.-(1.-b*(1.-e.a))*(1.-e.rgb); float d=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
  oC=vec4(c+(d-.5)/255.*step(.0001,dot(e,vec4(1.))),1.); }`;
// The complete fragment shaders of one effect; null where it doesn't bend or doesn't paint. The Android app uses the same text.
function sources(e, noise) {
  const field = e.meta.kind === 'field', common = HEAD + HASH + noise + (field ? FIELD : PATH) + '\n#line 1\n' + e.src + '\n', m = (field ? cutField : cut)(e.id);
  const none = (fn, z) => new RegExp(`${e.id}_${fn}\\s*\\([^)]*\\)\\s*\\{\\s*return\\s+${z}\\(\\s*0?\\.?0?\\s*\\)\\s*;\\s*\\}`).test(e.src.replace(/\/\/.*$/gm, ''));
  return { warp: none('warp', 'vec2') ? null : common + m.warp, paint: none('paint', 'vec4') ? null : common + m.paint.replace('LIT(', /repaint\(/.test(e.src) ? 'picture(' : 'lit(') };
}
const hex = c => [1, 3, 5].map(i => parseInt(c.slice(i, i + 2), 16) / 255);

// A drawn path keeps its sharp corners: it is smooth between them (Catmull-Rom) and then cut into evenly spaced points
const turnAt = (a, b, c) => { const u = [b[0] - a[0], b[1] - a[1]], v = [c[0] - b[0], c[1] - b[1]], m = Math.hypot(...u) * Math.hypot(...v); return m < 1e-12 ? 0 : Math.acos(Math.min(1, Math.max(-1, (u[0] * v[0] + u[1] * v[1]) / m))); };
const CORNER = .87; // about 50 degrees
function smoothStroke(pts) {
  if (pts.length === 1) pts = [pts[0], [pts[0][0], pts[0][1] - .02]];
  const o = [], sharp = pts.map((p, i) => i === 0 || i === pts.length - 1 || turnAt(pts[i - 1], p, pts[i + 1]) > CORNER), corners = [];
  for (let i = 0; i < pts.length - 1; i++) {
    const b = pts[i], c = pts[i + 1], a = sharp[i] ? [2 * b[0] - c[0], 2 * b[1] - c[1]] : pts[i - 1], d = sharp[i + 1] ? [2 * c[0] - b[0], 2 * c[1] - b[1]] : pts[i + 2]; if (i && sharp[i]) corners.push(o.length);
    for (let k = 0; k < 16; k++) {
      const t = k / 16, f = j => .5 * (2 * b[j] + (c[j] - a[j]) * t + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * t * t + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * t * t * t);
      o.push([f(0), f(1)]);
    }
  }
  o.push(pts[pts.length - 1]);
  const L = [0]; for (let i = 1; i < o.length; i++) L.push(L[i - 1] + Math.hypot(o[i][0] - o[i - 1][0], o[i][1] - o[i - 1][1]));
  const len = Math.max(L[L.length - 1], 1e-4), q = []; let j = 0;
  for (let i = 0; i < N_PTS; i++) {
    const s = len * i / END; while (j < o.length - 2 && L[j + 1] < s) j++;
    const k = Math.min(1, Math.max(0, (s - L[j]) / Math.max(L[j + 1] - L[j], 1e-9)));
    q.push([o[j][0] + (o[j + 1][0] - o[j][0]) * k, o[j][1] + (o[j + 1][1] - o[j][1]) * k]);
  }
  for (const c of corners) q[Math.min(END - 1, Math.max(1, Math.round(L[c] / len * END)))] = [...o[c]];
  return { pts: q, len };
}
// A shaky hand becomes a clean path: straight parts get straight, curves get even, corners stay where they were drawn
function tidy(raw) {
  const M = 64, L = [0]; for (let i = 1; i < raw.length; i++) L.push(L[i - 1] + Math.hypot(raw[i][0] - raw[i - 1][0], raw[i][1] - raw[i - 1][1])); const len = L[L.length - 1]; if (len < 1e-4) return [raw[0], [raw[0][0], raw[0][1] - .02]];
  let q = [], j = 0; for (let i = 0; i < M; i++) { const s = len * i / (M - 1); while (j < raw.length - 2 && L[j + 1] < s) j++; const k = Math.min(1, Math.max(0, (s - L[j]) / Math.max(L[j + 1] - L[j], 1e-9))); q.push([raw[j][0] + (raw[j + 1][0] - raw[j][0]) * k, raw[j][1] + (raw[j + 1][1] - raw[j][1]) * k]); }
  const w = 5, bend = q.map((p, i) => i < w || i >= M - w ? 0 : turnAt(q[i - w], p, q[i + w])), pin = q.map((p, i) => i === 0 || i === M - 1 || (bend[i] > .95 && bend[i] === Math.max(...bend.slice(Math.max(0, i - w), i + w + 1))));
  for (let n = 0; n < 6; n++) q = q.map((p, i) => pin[i] ? p : [0, 1].map(k => (q[i - 1][k] + 2 * p[k] + q[i + 1][k]) / 4));
  const eps = Math.max(.0045, len * .008), out = [], cut = (a, b) => { let m = 0, at = -1; const e = [q[b][0] - q[a][0], q[b][1] - q[a][1]], l = Math.hypot(...e) || 1e-9; for (let i = a + 1; i < b; i++) { const d = Math.abs(e[0] * (q[i][1] - q[a][1]) - e[1] * (q[i][0] - q[a][0])) / l; if (d > m) { m = d; at = i; } } if (m > eps) { cut(a, at); cut(at, b); } else out.push(q[a]); };
  let from = 0; for (let i = 1; i < M; i++) if (pin[i]) { cut(from, i); from = i; } out.push(q[M - 1]); return out;
}
// The shape controls every arrow has, whatever its effect
const SHAPE = { mode: 'along', n: 1, side: .5, fan: .2, fat: 1, size: 1, angle: -90, vary: .4, start: 0, gain: 1, tone: 0, behind: 0, over: 0 };
const defaults = m => ({ dials: m.dials.map(d => d.value), colors: m.colors.slice(0, 3), shape: { ...SHAPE, ...(m.shape || {}) } });
function makeArrow(fx, pts, opt = {}) { // pts in short-side units
  return { fx, raw: pts, dials: opt.dials || null, colors: opt.colors || null, shape: opt.shape || null, seed: opt.seed ?? Math.random() * 100 };
}
const rand = n => { const x = Math.sin(n * 127.1 + 11.7) * 43758.5453; return x - Math.floor(x); };
function pathOf(pts) {
  const s = smoothStroke(pts), P = new Float32Array(N_PTS * 4), T = new Float32Array(N_PTS * 2); let x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
  s.pts.forEach((p, i) => {
    const u = s.pts[Math.max(i - 1, 0)], v = s.pts[Math.min(i + 1, N_PTS - 1)], m = Math.hypot(v[0] - u[0], v[1] - u[1]) || 1;
    P.set([p[0], p[1], s.len * i / (N_PTS - 1), 0], i * 4); T.set([(v[0] - u[0]) / m, (v[1] - u[1]) / m], i * 2);
    x0 = Math.min(x0, p[0]); y0 = Math.min(y0, p[1]); x1 = Math.max(x1, p[0]); y1 = Math.max(y1, p[1]);
  });
  return { P, T, len: Math.max(s.len, .02), pts: s.pts, box: [x0, y0, x1, y1] };
}
function prep(a) { if (a.cache && a.cache.raw === a.raw) return a.cache; return a.cache = { raw: a.raw, ...pathOf(a.raw) }; }
// A brushed area: the effect only runs inside what was painted. Its arrow only says which way. The painted maps by area id:
const AREAS = new Map();
function lanes(a, m) { // arrows that fill the area, each as long as the area is at that place
  const M = AREAS.get(a.area.id); if (!M) return []; const k = Math.min(M.w, M.h), f = a.raw[0], l = a.raw[a.raw.length - 1], len = Math.hypot(l[0] - f[0], l[1] - f[1]) || 1, d = [(l[0] - f[0]) / len, (l[1] - f[1]) / len], on = [];
  let s0 = 9, s1 = -9, o0 = 9, o1 = -9, x0 = 9, x1 = -9, y0 = 9, y1 = -9;
  for (let y = 1; y < M.h; y += 3) for (let x = 1; x < M.w; x += 3) if (M.data[(y * M.w + x) * 2 + 1] < .5) { const px = x / k, py = y / k, s = px * d[0] + py * d[1], o = py * d[0] - px * d[1]; on.push([s, o]); s0 = Math.min(s0, s); s1 = Math.max(s1, s); o0 = Math.min(o0, o); o1 = Math.max(o1, o); x0 = Math.min(x0, px); x1 = Math.max(x1, px); y0 = Math.min(y0, py); y1 = Math.max(y1, py); }
  if (!on.length) return []; const W = o1 - o0 + .01, H = s1 - s0 + .01, clip = [x0 - .03, y0 - .03, x1 + .03, y1 + .03], P = (s, o) => [s * d[0] - o * d[1], s * d[1] + o * d[0]], line = (sa, sb, o, fat) => ({ pts: [P(sa, o), P(sb, o)], fat, clip });
  if (m.lay === 'cover') return [line(s0 - H * .06, s1 + H * .06, (o0 + o1) / 2, Math.max(.35, W / (2 * .16 * H * 1.12 * m.fill)))];
  if (m.lay === 'top') return [line(s0, s1, (o0 + o1) / 2, 1)];
  if (m.lay === 'middle') { const s = on.reduce((v, q) => v + q[0], 0) / on.length, o = on.reduce((v, q) => v + q[1], 0) / on.length; return [line(s, s + Math.max(W, H) * .62, o, 1)]; }
  const n = Math.min(m.fill || 8, Math.max(1, Math.round(W / Math.max(.055, H * .26)))), step = W / n, out = [];
  for (let i = 0; i < n; i++) { const a0 = o0 + i * step, own = on.filter(q => q[1] >= a0 && q[1] < a0 + step); if (own.length < 3) continue; const lo = Math.min(...own.map(q => q[0])), hi = Math.max(...own.map(q => q[0])), tall = Math.max(.04, hi - lo); out.push(line(lo - tall * .03, hi + tall * .10, a0 + step / 2, Math.min(2.6, Math.max(.7, step / (.24 * tall))))); }
  return out;
}
// Painted area and eraser together, in the eraser's own format: distance to where the effect must not go, and how much stays
function areaMap(painted, rub) { const n = painted.w * painted.h, data = new Float32Array(n * 2); for (let i = 0; i < n; i++) { data[i * 2] = Math.min(-painted.data[i * 2], rub ? rub.data[i * 2] : 1000); data[i * 2 + 1] = (1 - painted.data[i * 2 + 1]) * (rub ? rub.data[i * 2 + 1] : 1); } return { w: painted.w, h: painted.h, data }; }
// One drawn arrow becomes one or many streaks: along it, rising from it, out of both sides, or bursting from its start
function expand(a, m) {
  const s = { ...SHAPE, ...(m.shape || {}), ...(a.shape || {}) }, key = JSON.stringify(s) + a.seed + (a.area ? a.area.id : ''), c = prep(a);
  if (a.subs && a.subs.key === key && a.subs.raw === a.raw) return a.subs.list;
  const list = [], n = Math.max(1, Math.round(s.n)), at = k => { const i = Math.min(N_PTS - 2, Math.floor(k * (N_PTS - 1))), f = k * (N_PTS - 1) - i, p = c.pts[i], q = c.pts[i + 1]; return { p: [p[0] + (q[0] - p[0]) * f, p[1] + (q[1] - p[1]) * f], d: [c.T[i * 2], c.T[i * 2 + 1]] }; };
  const add = (pts, i, fat) => list.push({ ...pathOf(pts), seed: (a.seed + i * 17.31) % 100, start: s.start + (i ? s.vary * rand(a.seed + i * 3.7) : 0), fat: s.fat * (fat || 1) });
  if (a.area) { lanes(a, m).forEach((l, i) => { add([l.pts[0], l.pts[1].map((v, j) => l.pts[0][j] + (v - l.pts[0][j]) * (m.lay === 'lanes' ? .45 + .55 * s.size : s.size))], i, l.fat); const q = list[list.length - 1]; q.clip = l.clip; if (i) q.start = s.start + rand(a.seed + i * 3.7); }); a.subs = { key, raw: a.raw, list }; return list; }
  for (let i = 0; i < n; i++) {
    const r = k => rand(a.seed * .73 + i * 5.1 + k), short = i || n > 1 ? 1 - .55 * s.vary * r(1) : 1;
    if (s.mode === 'along') {
      const lane = (i - (n - 1) / 2) * (1 + .3 * s.vary * (r(2) - .5)), cut = short * s.size;
      const pts = c.pts.map((p, j) => { const u = j / (N_PTS - 1), o = lane * c.len * .16 * (s.side * 1.6 + s.fan * 3.2 * u), x = -c.T[j * 2 + 1], y = c.T[j * 2]; return [p[0] + x * o, p[1] + y * o]; });
      if (Math.abs(cut - 1) < .001) add(pts, i); else { const o = pts[0]; add(pts.map(p => [o[0] + (p[0] - o[0]) * cut, o[1] + (p[1] - o[1]) * cut]), i); }
    } else if (s.mode === 'burst') {
      const o = c.pts[0], q = c.pts[N_PTS - 1], g = Math.atan2(q[1] - o[1], q[0] - o[0]) + i * 2 * Math.PI / n + (i ? s.vary * (r(3) - .5) * 4 / n : 0), l = c.len * s.size * short;
      add([o, [o[0] + Math.cos(g) * l, o[1] + Math.sin(g) * l]], i);
    } else {
      const u = Math.min(.999, Math.max(0, (i + .5 + s.vary * .7 * (r(4) - .5)) / n)), q = at(u), tall = Math.min(.55, Math.max(.07, c.len * .42)) * s.size * short;
      let g = s.angle * Math.PI / 180; if (s.mode === 'sides') { const k = i % 2 ? 1 : -1; g = Math.atan2(q.d[0] * k, -q.d[1] * k); } g += s.vary * (r(5) - .5) * .5;
      const bend = s.vary * (r(6) - .5) * .5, x = Math.cos(g), y = Math.sin(g), step = c.len / n * (s.mode === 'sides' ? 2 : 1);
      add([q.p, [q.p[0] + (x - y * bend * .35) * tall * .5, q.p[1] + (y + x * bend * .35) * tall * .5], [q.p[0] + x * tall, q.p[1] + y * tall]], i, Math.min(2.6, Math.max(.8, step / (.32 * tall))));
    }
  }
  a.subs = { key, raw: a.raw, list }; return list;
}
// All arrows of a field effect as short straight pieces, with offsets chosen so neighbouring arrows move in step
function pieces(list, m, sdf) {
  const el = [], owner = [], lens = list.map(() => []);
  list.forEach((a, k) => { if (a.area) { const s = { ...SHAPE, ...(m.shape || {}), ...(a.shape || {}) }; for (const l of lanes(a, m)) { if (el.length >= MAX_E) break; const [p, q] = l.pts, L = Math.hypot(q[0] - p[0], q[1] - p[1]) || 1e-5; lens[k].push(L * 1.5); el.push({ p, q, d: [(q[0] - p[0]) / L, (q[1] - p[1]) / L], c: 0, r: Math.max(.10, L * .45 * l.fat + .06) * Math.max(1, s.size), gain: s.gain, inside: 1 }); owner.push(k); } return; }
    const c = prep(a), s = { ...SHAPE, ...(m.shape || {}), ...(a.shape || {}) }, chord = Math.hypot(c.pts[END][0] - c.pts[0][0], c.pts[END][1] - c.pts[0][1]), cuts = chord / c.len > .985 ? 1 : 4; lens[k].push(c.len);
    const inside = sdf ? (sdf.data[Math.min(sdf.h - 1, Math.max(0, Math.round(c.pts[0][1] * Math.min(sdf.w, sdf.h)))) * sdf.w + Math.min(sdf.w - 1, Math.max(0, Math.round(c.pts[0][0] * Math.min(sdf.w, sdf.h))))] < 0 ? -1 : 1) : 1;
    for (let i = 0; i < cuts && el.length < MAX_E; i++) { const p = c.pts[END * i / cuts], q = c.pts[END * (i + 1) / cuts], l = Math.hypot(q[0] - p[0], q[1] - p[1]) || 1e-5; el.push({ p, q, d: [(q[0] - p[0]) / l, (q[1] - p[1]) / l], c: c.len * i / cuts, r: Math.max(.03, Math.min(c.len * (m.radius || .55), cuts > 1 ? .75 * c.len / (2 * Math.sqrt(6 * Math.max(0, 1 - chord / c.len)) + 1e-3) : 9) * s.fat * s.size), gain: s.gain, inside }); owner.push(k); } });
  const off = new Array(list.length).fill(0);
  for (let n = 0; n < 24; n++) for (let k = 0; k < list.length; k++) { let w = 1e-9, v = 0;
    el.forEach((a, i) => { if (owner[i] !== k) return; el.forEach((b, j) => { if (owner[j] === k) return; const ma = [(a.p[0] + a.q[0]) / 2, (a.p[1] + a.q[1]) / 2], mb = [(b.p[0] + b.q[0]) / 2, (b.p[1] + b.q[1]) / 2], M = [(ma[0] + mb[0]) / 2, (ma[1] + mb[1]) / 2], R = a.r + b.r, D = ((ma[0] - mb[0]) ** 2 + (ma[1] - mb[1]) ** 2) / (R * R), g = Math.exp(-4 * D) * Math.max(0, a.d[0] * b.d[0] + a.d[1] * b.d[1]);
      const fa = (M[0] - a.p[0]) * a.d[0] + (M[1] - a.p[1]) * a.d[1] + a.c, fb = (M[0] - b.p[0]) * b.d[0] + (M[1] - b.p[1]) * b.d[1] + b.c + off[owner[j]]; w += g; v += g * (fb - fa); }); });
    if (k) off[k] = v / w; }
  const E0 = new Float32Array(MAX_E * 4), E1 = new Float32Array(MAX_E * 4); let b = [1e9, 1e9, -1e9, -1e9];
  el.forEach((e, i) => { E0.set([...e.p, ...e.q], i * 4); E1.set([e.c + off[owner[i]], e.r, e.gain, e.inside], i * 4); for (const p of [e.p, e.q]) b = [Math.min(b[0], p[0] - e.r), Math.min(b[1], p[1] - e.r), Math.max(b[2], p[0] + e.r), Math.max(b[3], p[1] + e.r)]; });
  return { E0, E1, owner, n: el.length, box: b, lens: lens.map(l => l.reduce((v, x) => v + x, 0) / Math.max(1, l.length)) };
}

// Motion sits on top of any effect. Settings for everything ('*'), for one effect (its id) or on one arrow (a.motion); the closest one wins.
// speed: rounds per 4 seconds, .5 to 4. pulse: strength beats like a heart. turns: arrows start one after another. fade: comes and goes.
const MOTION = { speed: 1, pulse: 0, turns: 0, fade: 0, length: 4 };
const moved = (a, motion, key) => a.motion?.[key] ?? motion?.[a.fx]?.[key] ?? motion?.['*']?.[key] ?? MOTION[key];
// A half speed needs at least 8 seconds, so that everything still makes whole rounds
const loopSeconds = (list, motion) => { const asked = motion?.['*']?.length ?? 4; return list.some(a => moved(a, motion, 'speed') % 1) ? Math.max(8, asked) : asked; };
function moment(a, i, n, t, list, motion, perLoop) { // where this arrow is in its own loop, and how strong it is now
  const L = loopSeconds(list, motion), sp = moved(a, motion, 'speed'), quick = Math.max(1, Math.round(sp * L / 4)), slow = Math.max(1, Math.round(sp)), late = moved(a, motion, 'turns') * i / Math.max(1, n), at = x => { const y = x - Math.floor(x); return y < 0 ? 0 : y; };
  const own = t * (perLoop ? slow : quick), u = at(t * slow - late), heart = at(t * quick - late), pulse = moved(a, motion, 'pulse'), fade = moved(a, motion, 'fade'), hump = (x, w) => Math.exp(-(((x + 1.5) % 1 - .5) ** 2) / w), beat = Math.min(1, hump(at(heart * 2), .006) + .6 * hump(at(heart * 2 - .22), .008)), ease = x => { x = Math.min(1, Math.max(0, x)); return x * x * (3 - 2 * x); };
  // Soft ending: up to a half it only calms down around the end, above that it also rests there before it picks up again
  const deep = Math.min(1, fade * 2), rest = Math.max(0, fade - .5) * .24, edge = .16 + .06 * fade, show = ease((Math.min(u, 1 - u) - rest) / edge);
  return { t: own, late, pace: perLoop ? Math.max(1, Math.round(Math.min(sp, 1) * L / 4)) : 1, secs: L / (perLoop ? slow : quick), gain: (1 - pulse * .8 * (1 - beat)) * (1 - deep * (1 - show)) };
}

function createEngine(canvas, effects, noise, onError) {
  const gl = canvas.getContext('webgl2', { preserveDrawingBuffer: true, alpha: false, antialias: false, powerPreference: 'high-performance' });
  if (!gl) throw new Error('This browser has no WebGL 2');
  if (!gl.getExtension('EXT_color_buffer_float') && !gl.getExtension('EXT_color_buffer_half_float')) throw new Error('This graphics chip cannot draw to half-float pictures');
  const quad = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, quad); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([0, 0, 1, 0, 0, 1, 1, 1]), gl.STATIC_DRAW);
  gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
  const shader = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); return s; };
  const vs = shader(gl.VERTEX_SHADER, VS);
  function program(name, src) {
    const fs = shader(gl.FRAGMENT_SHADER, src), p = gl.createProgram();
    gl.attachShader(p, vs); gl.attachShader(p, fs); gl.bindAttribLocation(p, 0, 'q'); gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) { onError(name, gl.getShaderInfoLog(fs) || gl.getProgramInfoLog(p) || 'link failed'); return null; }
    const loc = {}; const u = k => k in loc ? loc[k] : (loc[k] = gl.getUniformLocation(p, k));
    gl.useProgram(p); gl.uniform1i(u('uPic'), 0); gl.uniform1i(u('uSub'), 1); gl.uniform1i(u('uAux'), 2); gl.uniform1i(u('uErase'), 3);
    return { p, u };
  }
  const base = program('base', BASE_FS), join = program('join', JOIN_FS), screen = program('screen', SCREEN_FS), prog = {};
  function get(fx) {
    if (prog[fx]) return prog[fx];
    const e = effects.find(x => x.id === fx); if (!e) return prog[fx] = {};
    const src = sources(e, noise);
    return prog[fx] = { warp: src.warp && program(e.id + ' warp', src.warp), paint: src.paint && program(e.id + ' paint', src.paint), meta: e.meta };
  }
  function tex(filter, wrap) { const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filter);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, wrap); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, wrap); return t; }
  function photo(src, sdf) {
    gl.activeTexture(gl.TEXTURE0); const t = tex(gl.LINEAR, gl.MIRRORED_REPEAT); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, src);
    const s = tex(gl.LINEAR, gl.CLAMP_TO_EDGE); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.R16F, sdf ? sdf.w : 1, sdf ? sdf.h : 1, 0, gl.RED, gl.FLOAT, sdf ? sdf.data : new Float32Array([1000]));
    return { t, s, sdf, has: sdf ? 1 : 0, w: src.width, h: src.height, erase: null, motion: null, free() { gl.deleteTexture(t); gl.deleteTexture(s); setErase(this, null); } };
  }
  // maps: Map from effect id, or '*' for every effect, to an eraser map
  function setErase(ph, maps) {
    if (ph.erase) for (const t of new Set(ph.erase.values())) gl.deleteTexture(t); ph.erase = null; if (!maps || !maps.size) return;
    gl.activeTexture(gl.TEXTURE3); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1); ph.erase = new Map([...maps].map(([k, m]) => { const t = tex(gl.LINEAR, gl.CLAMP_TO_EDGE); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RG16F, m.w, m.h, 0, gl.RG, gl.FLOAT, m.data); return [k, t]; }));
  }
  const targets = {};
  function target(w, h) {
    const k = w + 'x' + h; if (targets[k]) return targets[k];
    const mk = (fmt, type, filter, wrap) => { const t = tex(filter, wrap); gl.texImage2D(gl.TEXTURE_2D, 0, fmt, w, h, 0, gl.RGBA, type, null); const f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, f); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0);
      if (gl.checkFramebufferStatus(gl.FRAMEBUFFER) !== gl.FRAMEBUFFER_COMPLETE) throw new Error('This graphics chip refused a drawing target'); return { t, f }; };
    gl.activeTexture(gl.TEXTURE0);
    return targets[k] = { warp: mk(gl.RGBA16F, gl.HALF_FLOAT, gl.NEAREST, gl.CLAMP_TO_EDGE), pic: mk(gl.RGBA8, gl.UNSIGNED_BYTE, gl.LINEAR, gl.MIRRORED_REPEAT), glow: mk(gl.RGBA16F, gl.HALF_FLOAT, gl.LINEAR, gl.CLAMP_TO_EDGE), one: mk(gl.RGBA16F, gl.HALF_FLOAT, gl.LINEAR, gl.CLAMP_TO_EDGE), out: mk(gl.RGBA8, gl.UNSIGNED_BYTE, gl.LINEAR, gl.CLAMP_TO_EDGE), under: mk(gl.RGBA8, gl.UNSIGNED_BYTE, gl.LINEAR, gl.MIRRORED_REPEAT) };
  }
  function dropTargets(keep) { for (const k in targets) if (!keep.includes(k)) { for (const x of Object.values(targets[k])) { gl.deleteTexture(x.t); gl.deleteFramebuffer(x.f); } delete targets[k]; } }
  const bind = (unit, t) => { gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, t); };
  function use(pr, w, h, box, flip) {
    const s = Math.min(w, h), u = pr.u; gl.useProgram(pr.p); gl.uniform2f(u('uDim'), w / s, h / s); gl.uniform1f(u('uFlip'), flip || 1);
    gl.uniform4f(u('uBox'), ...(box || [0, 0, w / s, h / s])); return u;
  }
  const dialsOf = (a, m) => [...Array(8)].map((_, i) => { const d = m.dials[i]; if (!d) return 0; const v = (a.dials || [])[i] ?? d.value; return d.step ? Math.round(v / d.step) * d.step : v; });
  function common(u, a, m, ph, w, h, gain) {
    const s = { ...SHAPE, ...(m.shape || {}), ...(a.shape || {}) };
    gl.uniform1f(u('uHasSub'), ph.has); gl.uniform1f(u('uAspect'), h / w); gl.uniform1f(u('uGain'), s.gain * gain); gl.uniform1f(u('uTone'), s.tone); gl.uniform1f(u('uBehind'), s.behind && ph.has ? 1 : 0); const rub = ph.erase && ((a.area && ph.erase.get(a.area.id)) || ph.erase.get(a.fx) || ph.erase.get('*')); gl.uniform1f(u('uHasErase'), rub ? 1 : 0); bind(3, rub || null);
    gl.uniform1fv(u('uDial[0]'), dialsOf(a, m)); gl.uniform3fv(u('uCol[0]'), (a.colors || m.colors).slice(0, 3).flatMap(hex));
  }
  function arrows(list, kind, ph, w, h, t, all) {
    const s = Math.min(w, h), crowd = new Set(all.filter(a => a.fx === list[0]?.fx).map(a => Math.floor(a.seed))).size;
    for (const [i, a] of list.entries()) { const now = moment(a, i, list.length, t, all, ph.motion, get(a.fx).meta?.perLoop); if (now.gain <= .001) continue;
      const p = get(a.fx), pr = p[kind]; if (!pr) continue; const m = p.meta;
      for (const c of expand(a, m)) {
        const span = Math.min(c.len, 1.1 * Math.hypot(c.box[2] - c.box[0], c.box[3] - c.box[1])), width = .16 * span, reach = ((m.reach || 1.2) * span) // a curled-up path isn't drawn as wide as its full length
          * Math.max(1, c.fat) + .02;
        const b = [Math.max(0, c.box[0] - reach), Math.max(0, c.box[1] - reach), Math.min(w / s, c.box[2] + reach), Math.min(h / s, c.box[3] + reach)];
        if (c.clip) { b[0] = Math.max(b[0], c.clip[0]); b[1] = Math.max(b[1], c.clip[1]); b[2] = Math.min(b[2], c.clip[2]); b[3] = Math.min(b[3], c.clip[3]); }
        if (b[0] >= b[2] || b[1] >= b[3]) continue;
        const u = use(pr, w, h, b), T = now.t + c.start - now.late; common(u, a, m, ph, w, h, now.gain);
        gl.uniform1f(u('uT'), t === 1 && !c.start && !now.late ? 1 : T - Math.floor(T)); gl.uniform2f(u('uPace'), now.pace, now.secs); gl.uniform1f(u('uCrowd'), crowd); gl.uniform4f(u('uArrow'), c.len, width, c.seed, reach); gl.uniform1f(u('uFat'), c.fat);
        gl.uniform4fv(u('uPts[0]'), c.P); gl.uniform2fv(u('uTan[0]'), c.T); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      }
    }
  }
  function field(list, pr, m, ph, w, h, t, all) {
    if (!pr || !list.length) return; const s = Math.min(w, h), f = pieces(list, m, ph.sdf), b = [Math.max(0, f.box[0]), Math.max(0, f.box[1]), Math.min(w / s, f.box[2]), Math.min(h / s, f.box[3])];
    if (b[0] >= b[2] || b[1] >= b[3]) return;
    const sets = new Map(); list.forEach((a, i) => { const k = JSON.stringify([a.dials, a.colors, a.shape?.tone || 0, a.motion || 0, a.area ? a.area.id : 0]); if (!sets.has(k)) sets.set(k, []); sets.get(k).push(i); });
    for (const own of sets.values()) { const a = list[own[0]], now = moment({ ...a, motion: { ...(a.motion || {}), turns: 0 } }, 0, 1, t, all, ph.motion), mine = new Float32Array(MAX_E); f.owner.forEach((o, i) => mine[i] = own.includes(o) ? 1 : 0); const u = use(pr, w, h, b); common(u, { ...a, shape: { ...(a.shape || {}), gain: 1 } }, m, ph, w, h, now.gain);
    gl.uniform1f(u('uT'), t === 1 ? 1 : now.t - Math.floor(now.t)); gl.uniform4fv(u('uE0[0]'), f.E0); gl.uniform4fv(u('uE1[0]'), f.E1); gl.uniform1fv(u('uMine[0]'), mine); gl.uniform1i(u('uECount'), f.n); gl.uniform1f(u('uSize'), own.reduce((s, i) => s + f.lens[i], 0) / own.length); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); }
  }
  function pass(list, kind, ph, w, h, t, all) { const p = get(list[0].fx); if (p.meta.kind === 'field') field(list, p[kind], p.meta, ph, w, h, t, all); else arrows(list, kind, ph, w, h, t, all); }
  // "Affect other effects": everything drawn so far becomes the picture, and these arrows then bend and cover all of it
  function draw(ph, all, t, w, h, toScreen) {
    const T = target(w, h), list = all.filter(a => !a.off), over = list.filter(a => a.shape && a.shape.over), under = list.filter(a => !(a.shape && a.shape.over));
    if (over.length && under.length) { layer(ph, ph.t, under, t, w, h, T.under.f, 1, list); layer(ph, T.under.t, over, t, w, h, toScreen ? null : T.out.f, toScreen ? -1 : 1, list); }
    else layer(ph, ph.t, over.length ? over : under, t, w, h, toScreen ? null : T.out.f, toScreen ? -1 : 1, list);
  }
  function layer(ph, source, list, t, w, h, to, flip, all) {
    const T = target(w, h); gl.viewport(0, 0, w, h); gl.clearColor(0, 0, 0, 0);
    const groups = new Map(); for (const a of list) { if (!groups.has(a.fx)) groups.set(a.fx, []); groups.get(a.fx).push(a); }
    bind(0, source); bind(1, ph.s); bind(2, null);
    gl.bindFramebuffer(gl.FRAMEBUFFER, T.warp.f); gl.clear(gl.COLOR_BUFFER_BIT); gl.enable(gl.BLEND); gl.blendEquation(gl.FUNC_ADD); gl.blendFunc(gl.ONE, gl.ONE);
    for (const l of groups.values()) pass(l, 'warp', ph, w, h, t, all);
    gl.disable(gl.BLEND); gl.bindFramebuffer(gl.FRAMEBUFFER, T.pic.f); bind(2, T.warp.t); use(base, w, h); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    bind(0, T.pic.t); gl.bindFramebuffer(gl.FRAMEBUFFER, T.glow.f); gl.clear(gl.COLOR_BUFFER_BIT);
    for (const l of groups.values()) { if (!get(l[0].fx).paint) continue;
      // Arrows of one effect join by "brightest wins", so crossing flames become one flame and never a white blot; effects then mix as light.
      const many = l.length > 1 || (get(l[0].fx).meta.kind !== 'field' && expand(l[0], get(l[0].fx).meta).length > 1);
      gl.enable(gl.BLEND); bind(2, T.warp.t);
      if (!many) { gl.bindFramebuffer(gl.FRAMEBUFFER, T.glow.f); gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_COLOR, gl.ONE, gl.ONE_MINUS_SRC_ALPHA); pass(l, 'paint', ph, w, h, t, all); continue; }
      gl.bindFramebuffer(gl.FRAMEBUFFER, T.one.f); gl.clear(gl.COLOR_BUFFER_BIT); if (get(l[0].fx).meta.kind === 'field') gl.blendFunc(gl.ONE, gl.ONE); else gl.blendEquation(gl.MAX); pass(l, 'paint', ph, w, h, t, all); gl.blendEquation(gl.FUNC_ADD);
      gl.bindFramebuffer(gl.FRAMEBUFFER, T.glow.f); bind(2, T.one.t); gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_COLOR, gl.ONE, gl.ONE_MINUS_SRC_ALPHA); use(screen, w, h); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); }
    gl.disable(gl.BLEND); gl.bindFramebuffer(gl.FRAMEBUFFER, to); bind(2, T.glow.t); use(join, w, h, null, flip); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  }
  function pixels(ph, list, t, w, h) { draw(ph, list, t, w, h, false); const b = new Uint8ClampedArray(w * h * 4); gl.readPixels(0, 0, w, h, gl.RGBA, gl.UNSIGNED_BYTE, b); return b; }
  return { gl, photo, setErase, draw, pixels, get, dropTargets };
}

function example(meta, aspect) { // 0..1 of width and height -> short-side units
  const sx = aspect >= 1 ? 1 : 1 / aspect, sy = aspect >= 1 ? aspect : 1;
  return meta.example.map((l, i) => makeArrow(meta.id, l.map(p => [p[0] * sx, p[1] * sy]), { seed: 7.3 + i * 13.7, shape: { ...SHAPE, ...(meta.shape || {}), ...((meta.exampleShape || [])[i] || {}) } }));
}
function exampleErase(meta, aspect) {
  const sx = aspect >= 1 ? 1 : 1 / aspect, sy = aspect >= 1 ? aspect : 1;
  return (meta.exampleErase || []).map(e => ({ size: .05, soft: .5, similar: 0, back: 0, fx: '*', ...e, pts: e.pts.map(p => [p[0] * sx, p[1] * sy]) }));
}

// Distance to an outline (Felzenszwalb and Huttenlocher's exact transform), in short-side units
function sdfFrom(mask, w, h) {
  const run = f => {
    const d = new Float64Array(w * h); for (let i = 0; i < d.length; i++) d[i] = f(i) ? 0 : 1e12;
    const n = Math.max(w, h), v = new Int32Array(n), z = new Float64Array(n + 1), g = new Float64Array(n);
    const line = (off, st, len) => { for (let q = 0; q < len; q++) g[q] = d[off + q * st]; let k = 0; v[0] = 0; z[0] = -1e20; z[1] = 1e20;
      for (let q = 1; q < len; q++) { let s; do { const r = v[k]; s = (g[q] + q * q - g[r] - r * r) / (2 * q - 2 * r); } while (s <= z[k] && --k > -1); k++; v[k] = q; z[k] = s; z[k + 1] = 1e20; }
      k = 0; for (let q = 0; q < len; q++) { while (z[k + 1] < q) k++; d[off + q * st] = (q - v[k]) ** 2 + g[v[k]]; } };
    for (let x = 0; x < w; x++) line(x, w, h); for (let y = 0; y < h; y++) line(y * w, 1, w); return d;
  };
  const out = run(i => mask[i] > 127), inn = run(i => mask[i] <= 127), s = Math.min(w, h), data = new Float32Array(w * h);
  for (let i = 0; i < data.length; i++) data[i] = (Math.sqrt(out[i]) - Math.sqrt(inn[i])) / s; return { w, h, data };
}

// The eraser. Strokes stay a list, so everything can be undone or brought back; this turns them into one map per effect.
// stroke: pts and size (brush radius) in short-side units, soft 0..1, similar 0/1, back 0/1 (bring the effect back), fx ('*' = every effect)
const ERASE_SIDE = 480;
function eraseMaps(strokes, photo) { // photo: { w, h, rgba } at the maps' size
  const maps = new Map(), ids = new Set(['*', ...strokes.map(s => s.fx)]); if (!strokes.length) return maps;
  for (const id of ids) { const own = strokes.filter(s => s.fx === '*' || s.fx === id); if (own.length) maps.set(id, eraseMap(own, photo)); } return maps;
}
function eraseMap(strokes, { w, h, rgba }) {
  const gone = new Float32Array(w * h), k = Math.min(w, h), near = new Float32Array(w * h), from = new Int32Array(w * h);
  for (const s of strokes) {
    const q = s.pts.map(p => [p[0] * k, p[1] * k]), R = Math.max(1.2, s.size * k), inner = R * (.92 - .87 * s.soft); if (q.length === 1) q.push([q[0][0] + .01, q[0][1]]);
    const X0 = Math.max(0, Math.floor(Math.min(...q.map(p => p[0])) - R)), X1 = Math.min(w - 1, Math.ceil(Math.max(...q.map(p => p[0])) + R)), Y0 = Math.max(0, Math.floor(Math.min(...q.map(p => p[1])) - R)), Y1 = Math.min(h - 1, Math.ceil(Math.max(...q.map(p => p[1])) + R));
    for (let y = Y0; y <= Y1; y++) near.fill(1e9, y * w + X0, y * w + X1 + 1);
    for (let i = 0; i < q.length - 1; i++) {
      const [ax, ay] = q[i], [bx, by] = q[i + 1], ex = bx - ax, ey = by - ay, l = ex * ex + ey * ey || 1e-6;
      const x0 = Math.max(0, Math.floor(Math.min(ax, bx) - R)), x1 = Math.min(w - 1, Math.ceil(Math.max(ax, bx) + R)), y0 = Math.max(0, Math.floor(Math.min(ay, by) - R)), y1 = Math.min(h - 1, Math.ceil(Math.max(ay, by) + R));
      for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) {
        const u = Math.min(1, Math.max(0, ((x + .5 - ax) * ex + (y + .5 - ay) * ey) / l)), cx = ax + ex * u, cy = ay + ey * u, d = (x + .5 - cx) ** 2 + (y + .5 - cy) ** 2, at = y * w + x;
        if (d < near[at]) { near[at] = d; from[at] = Math.min(h - 1, Math.max(0, cy | 0)) * w + Math.min(w - 1, Math.max(0, cx | 0)); }
      }
    }
    for (let y = Y0; y <= Y1; y++) for (let x = X0; x <= X1; x++) {
      const at = y * w + x, d = Math.sqrt(near[at]); if (d >= R) continue;
      const e = Math.min(1, Math.max(0, (d - inner) / (R - inner))); let a = 1 - e * e * (3 - 2 * e);
      if (s.similar) { // only what looks like the colour under the middle of the brush; light and shade count less than hue
        const c = at * 4, m = from[at] * 4, dr = rgba[c] - rgba[m], dg = rgba[c + 1] - rgba[m + 1], db = rgba[c + 2] - rgba[m + 2], light = dr * .3 + dg * .59 + db * .11;
        const v = Math.min(1, Math.max(0, (Math.sqrt(light * light * .5 + (dr - light) ** 2 + (dg - light) ** 2 + (db - light) ** 2) - 26) / 22)); a *= 1 - v * v * (3 - 2 * v);
      }
      gone[at] = s.back ? gone[at] * (1 - a) : Math.max(gone[at], a);
    }
  }
  const sdf = sdfFrom(gone.map(v => v * 255), w, h).data, data = new Float32Array(w * h * 2);
  for (let i = 0; i < sdf.length; i++) { data[i * 2] = Math.min(1000, sdf[i]); data[i * 2 + 1] = 1 - gone[i]; }
  return { w, h, data };
}

const AREA_DEFAULT = { soft: .45, similar: 0, back: 0, fx: '*' };
