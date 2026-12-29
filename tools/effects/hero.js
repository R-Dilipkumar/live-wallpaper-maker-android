// A drawn test picture: hero with cape, hair and sword on a lake shore at dusk, plus an exact outline of the hero.
function drawHero(W = 720, H = 1560) {
  const mk = (w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; };
  const c = mk(W, H), x = c.getContext('2d'), S = W; let sd = 7; const rnd = () => (sd = (sd * 16807) % 2147483647) / 2147483647;
  const lin = (x0, y0, x1, y1, st) => { const g = x.createLinearGradient(x0, y0, x1, y1); st.forEach(([o, k]) => g.addColorStop(o, k)); return g; };
  const hor = H * .60;
  x.fillStyle = lin(0, 0, 0, hor, [[0, '#101935'], [.35, '#2b3566'], [.65, '#7a5178'], [.86, '#d98363'], [1, '#ffc27a']]); x.fillRect(0, 0, W, hor);
  for (let i = 0; i < 130; i++) { x.fillStyle = `rgba(255,255,255,${.15 + .6 * rnd()})`; const r = .5 + rnd() * 1.1; x.fillRect(rnd() * W, rnd() * hor * .5, r * 1.6, r * 1.6); }
  let g = x.createRadialGradient(W * .74, H * .5, 0, W * .74, H * .5, W * .6); g.addColorStop(0, 'rgba(255,236,190,.95)'); g.addColorStop(.12, 'rgba(255,214,150,.75)'); g.addColorStop(1, 'rgba(255,170,110,0)'); x.fillStyle = g; x.fillRect(0, 0, W, hor);
  x.filter = 'blur(9px)';
  for (let i = 0; i < 95; i++) { const b = i % 5, cy = H * (.16 + .075 * b) + rnd() * 34, cx = (b * 211 + rnd() * 420) % (W * 1.2) - W * .1; x.fillStyle = `rgba(${215 + 30 * rnd() | 0},${150 + 60 * rnd() | 0},${165 + 30 * rnd() | 0},${.10 + .14 * rnd()})`; x.beginPath(); x.ellipse(cx, cy, 40 + rnd() * 90, 9 + rnd() * 20, 0, 0, 7); x.fill(); }
  x.filter = 'none';
  const ridge = (y, amp, col, k) => { x.fillStyle = col; x.beginPath(); x.moveTo(0, hor); for (let i = 0; i <= W; i += 6) { const u = i / W * k; x.lineTo(i, y - amp * (.5 * Math.abs(Math.sin(u * 3.1 + k)) + .28 * Math.abs(Math.sin(u * 7.3)) + .1 * Math.sin(u * 23) + .05 * Math.sin(u * 61))); } x.lineTo(W, hor); x.fill(); };
  ridge(hor - 12, 230, '#5b4a72', 1.7); ridge(hor - 4, 150, '#3c3558', 2.6); ridge(hor, 62, '#251f3d', 5.1);
  x.save(); x.beginPath(); x.rect(0, hor, W, H - hor); x.clip(); x.translate(0, hor * 2); x.scale(1, -1); x.globalAlpha = .82; x.drawImage(c, 0, 0, W, hor, 0, 0, W, hor); x.restore();
  x.fillStyle = lin(0, hor, 0, H, [[0, 'rgba(18,30,60,.25)'], [.5, 'rgba(12,30,54,.55)'], [1, 'rgba(6,16,32,.85)']]); x.fillRect(0, hor, W, H - hor);
  for (let i = 0; i < 420; i++) { const u = rnd(), y = hor + 4 + u * u * (H - hor), w = (14 + 90 * rnd()) * (.3 + u); const sun = Math.exp(-(((x._ = rnd() * W) - W * .74) ** 2) / (W * W * .02)); x.fillStyle = `rgba(255,${200 + 30 * sun | 0},${170 + 20 * sun | 0},${.04 + .34 * sun * (1 - u * .6)})`; x.fillRect(x._ - w / 2, y, w, 1 + 2.4 * u); }
  x.fillStyle = lin(0, H * .82, 0, H, [[0, '#3a2f3f'], [.25, '#1f1a28'], [1, '#0b0a12']]); x.beginPath(); x.moveTo(0, H * .9); x.bezierCurveTo(W * .15, H * .86, W * .24, H * .835, W * .42, H * .838); x.bezierCurveTo(W * .62, H * .835, W * .72, H * .865, W, H * .93); x.lineTo(W, H); x.lineTo(0, H); x.fill();
  for (let i = 0; i < 260; i++) { const gx = rnd() * W, gy = H * (.87 + .13 * rnd()); x.strokeStyle = `rgba(${90 + 70 * rnd() | 0},${70 + 40 * rnd() | 0},${80 + 30 * rnd() | 0},.35)`; x.lineWidth = 1 + rnd(); x.beginPath(); x.moveTo(gx, gy); x.quadraticCurveTo(gx + 4, gy - 9, gx + 9 * rnd() + 2, gy - 12 - 16 * rnd()); x.stroke(); }
  const m = mk(W, H), mx = m.getContext('2d'); mx.fillStyle = '#000'; mx.fillRect(0, 0, W, H);
  const X = v => W * .5 + v * S, Y = v => H * .85 + v * S; // hero space: 0,0 = between the feet, y up is negative, 1 = picture width
  const put = (pts, fill, edge) => { for (const [k, f] of [[x, fill], [mx, '#fff']]) { k.beginPath(); k.moveTo(X(pts[0][0]), Y(pts[0][1])); for (const q of pts.slice(1)) q.length === 2 ? k.lineTo(X(q[0]), Y(q[1])) : k.bezierCurveTo(X(q[0]), Y(q[1]), X(q[2]), Y(q[3]), X(q[4]), Y(q[5])); k.closePath(); k.fillStyle = f; k.fill(); }
    if (edge) { x.save(); x.clip(); x.strokeStyle = edge; x.lineWidth = 5; x.filter = 'blur(2px)'; x.beginPath(); x.moveTo(X(pts[0][0]) - 1, Y(pts[0][1])); for (const q of pts.slice(1)) q.length === 2 ? x.lineTo(X(q[0]) - 1, Y(q[1])) : x.bezierCurveTo(X(q[0]) - 1, Y(q[1]), X(q[2]) - 1, Y(q[3]), X(q[4]) - 1, Y(q[5])); x.closePath(); x.stroke(); x.restore(); x.filter = 'none'; } };
  const cape = lin(X(-.1), 0, X(.3), 0, [[0, '#5a1420'], [.35, '#a8283a'], [.55, '#6e1826'], [.75, '#c23a42'], [1, '#e0604e']]);
  put([[-.075, -.60], [-.12, -.42, -.13, -.2, -.115, -.03], [-.03, .0, .05, -.05, .13, -.035], [.2, -.03, .24, -.09, .31, -.12], [.24, -.25, .16, -.42, .085, -.60]], cape, 'rgba(255,190,130,.75)');
  for (let i = 0; i < 6; i++) { x.strokeStyle = i % 2 ? 'rgba(40,5,14,.45)' : 'rgba(255,150,120,.28)'; x.lineWidth = 5; x.beginPath(); x.moveTo(X(-.05 + i * .022), Y(-.57)); x.bezierCurveTo(X(-.07 + i * .035), Y(-.4), X(-.07 + i * .05), Y(-.2), X(-.09 + i * .068), Y(-.05 - i * .008)); x.stroke(); }
  put([[-.055, -.3], [-.07, -.15], [-.075, -.0], [-.02, .0], [-.012, -.14], [.0, -.28], [.014, -.14], [.03, .005], [.085, .005], [.07, -.15], [.055, -.32]], lin(0, Y(-.3), 0, Y(0), [[0, '#2a2c3e'], [1, '#14141f']]), 'rgba(255,190,130,.5)');
  put([[-.078, -.6], [-.05, -.635, .05, -.635, .085, -.6], [.088, -.48, .066, -.4, .066, -.29], [.02, -.275, -.03, -.275, -.066, -.29], [-.066, -.4, -.088, -.48, -.078, -.6]], lin(X(-.08), 0, X(.09), 0, [[0, '#2c3448'], [.6, '#46506a'], [1, '#c99570']]), 'rgba(255,205,150,.8)');
  put([[-.07, -.605], [-.11, -.6, -.14, -.5, -.165, -.405], [-.15, -.385], [-.13, -.385], [-.1, -.46, -.08, -.5, -.06, -.52]], '#343d55', 'rgba(255,200,150,.5)');
  put([[-.178, -.42], [-.12, -.395], [-.125, -.38], [-.183, -.405]], '#c9a04e'); put([[-.158, -.44], [-.142, -.434], [-.162, -.385], [-.178, -.391]], '#5a3a22');
  put([[-.162, -.405], [-.144, -.397], [-.232, -.04], [-.24, .02], [-.246, -.045]], lin(X(-.24), 0, X(-.15), 0, [[0, '#f4f7ff'], [.5, '#9fb0cf'], [1, '#fff3dc']]));
  put([[.07, -.6], [.115, -.58, .12, -.47, .1, -.36], [.085, -.35], [.072, -.37], [.075, -.46, .06, -.5, .05, -.54]], '#3b445c', 'rgba(255,205,150,.8)');
  put([[-.02, -.65], [.022, -.65], [.024, -.61], [-.022, -.61]], '#b98566');
  put([[0, -.755], [.045, -.755, .05, -.7, .034, -.665], [.02, -.64, -.02, -.64, -.034, -.665], [-.05, -.7, -.045, -.755, 0, -.755]], '#d9a27e', 'rgba(255,220,170,.8)');
  put([[-.05, -.67], [-.065, -.76, -.02, -.8, .015, -.785], [.07, -.78, .13, -.74, .235, -.75], [.19, -.72, .17, -.71, .2, -.67], [.15, -.68, .12, -.66, .13, -.62], [.09, -.65, .06, -.62, .045, -.6], [.03, -.66, -.02, -.7, -.05, -.67]], lin(X(-.05), 0, X(.23), 0, [[0, '#2a1a1c'], [.5, '#6b3524'], [1, '#e08a4a']]), 'rgba(255,190,120,.9)');
  for (let i = 0; i < 9; i++) { x.strokeStyle = i % 2 ? 'rgba(255,180,110,.35)' : 'rgba(25,10,12,.4)'; x.lineWidth = 2; x.beginPath(); x.moveTo(X(-.02 + i * .004), Y(-.775 + i * .013)); x.bezierCurveTo(X(.05), Y(-.77 + i * .014), X(.1), Y(-.735 + i * .012), X(.165 - i * .006), Y(-.735 + i * .012)); x.stroke(); }
  const sw = 288, sh = Math.round(sw * H / W), k = mk(sw, sh), kx = k.getContext('2d'); kx.drawImage(m, 0, 0, sw, sh); const d = kx.getImageData(0, 0, sw, sh).data, mask = new Uint8Array(sw * sh); for (let i = 0; i < mask.length; i++) mask[i] = d[i * 4];
  return { canvas: c, sdf: sdfFrom(mask, sw, sh) };
}
