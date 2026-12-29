#version 300 es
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
float hash(float n){ n=fract(n*.1031); n*=n+33.33; n*=n+n; return fract(n); }
// psrdnoise2, MIT, see psrdnoise2-licence.txt
float psrdnoise(vec2 x, vec2 period, float alpha, out vec2 gradient) {

	// Transform to simplex space (axis-aligned hexagonal grid)
	vec2 uv = vec2(x.x + x.y*0.5, x.y);

	// Determine which simplex we're in, with i0 being the "base"
	vec2 i0 = floor(uv);
	vec2 f0 = fract(uv);
	// o1 is the offset in simplex space to the second corner
	float cmp = step(f0.y, f0.x);
	vec2 o1 = vec2(cmp, 1.0-cmp);

	// Enumerate the remaining simplex corners
	vec2 i1 = i0 + o1;
	vec2 i2 = i0 + vec2(1.0, 1.0);

	// Transform corners back to texture space
	vec2 v0 = vec2(i0.x - i0.y * 0.5, i0.y);
	vec2 v1 = vec2(v0.x + o1.x - o1.y * 0.5, v0.y + o1.y);
	vec2 v2 = vec2(v0.x + 0.5, v0.y + 1.0);

	// Compute vectors from v to each of the simplex corners
	vec2 x0 = x - v0;
	vec2 x1 = x - v1;
	vec2 x2 = x - v2;

	vec3 iu, iv;
	vec3 xw, yw;

	// Wrap to periods, if desired
	if(any(greaterThan(period, vec2(0.0)))) {
		xw = vec3(v0.x, v1.x, v2.x);
		yw = vec3(v0.y, v1.y, v2.y);
		if(period.x > 0.0)
			xw = mod(vec3(v0.x, v1.x, v2.x), period.x);
		if(period.y > 0.0)
			yw = mod(vec3(v0.y, v1.y, v2.y), period.y);
		// Transform back to simplex space and fix rounding errors
		iu = floor(xw + 0.5*yw + 0.5);
		iv = floor(yw + 0.5);
	} else { // Shortcut if neither x nor y periods are specified
		iu = vec3(i0.x, i1.x, i2.x);
		iv = vec3(i0.y, i1.y, i2.y);
	}

	// Compute one pseudo-random hash value for each corner
	vec3 hash = mod(iu, 289.0);
	hash = mod((hash*51.0 + 2.0)*hash + iv, 289.0);
	hash = mod((hash*34.0 + 10.0)*hash, 289.0);

	// Pick a pseudo-random angle and add the desired rotation
	vec3 psi = hash * 0.07482 + alpha;
	vec3 gx = cos(psi);
	vec3 gy = sin(psi);

	// Reorganize for dot products below
	vec2 g0 = vec2(gx.x,gy.x);
	vec2 g1 = vec2(gx.y,gy.y);
	vec2 g2 = vec2(gx.z,gy.z);

	// Radial decay with distance from each simplex corner
	vec3 w = 0.8 - vec3(dot(x0, x0), dot(x1, x1), dot(x2, x2));
	w = max(w, 0.0);
	vec3 w2 = w * w;
	vec3 w4 = w2 * w2;

	// The value of the linear ramp from each of the corners
	vec3 gdotx = vec3(dot(g0, x0), dot(g1, x1), dot(g2, x2));

	// Multiply by the radial decay and sum up the noise value
	float n = dot(w4, gdotx);

	// Compute the first order partial derivatives
	vec3 w3 = w2 * w;
	vec3 dw = -8.0 * w3 * gdotx;
	vec2 dn0 = w4.x * g0 + dw.x * x0;
	vec2 dn1 = w4.y * g1 + dw.y * x1;
	vec2 dn2 = w4.z * g2 + dw.z * x2;
	gradient = 10.9 * (dn0 + dn1 + dn2);

	// Scale the return value to fit nicely into the range [-1,1]
	return 10.9 * n;
}

struct Path { float along, across, t, len, width, seed; vec2 dir, root, tip; float dial[8]; vec3 core; vec3 mid; vec3 edge; };
uniform vec4 uPts[25]; uniform vec2 uTan[25]; uniform vec4 uArrow; /* len, width, seed, reach */ uniform float uDial[8]; uniform float uFat; uniform vec3 uCol[3];
float uDist;
Path makePath(vec2 p){
  Path a; a.len=uArrow.x; a.width=uArrow.y; a.seed=uArrow.z; a.root=uPts[0].xy; a.tip=uPts[24].xy;
  for(int i=0;i<8;i++) a.dial[i]=uDial[i]; a.core=uCol[0]; a.mid=uCol[1]; a.edge=uCol[2];
  float best=1e9; a.along=0.; a.across=0.; a.dir=uTan[0];
  for(int i=0;i<24;i++){
    vec2 s=uPts[i].xy, e=uPts[i+1].xy-s, w=p-s; float l2=max(dot(e,e),1e-12), k=dot(w,e)/l2, c=clamp(k,0.,1.);
    vec2 r=w-e*c; float d=dot(r,r);
    if(d<best){ best=d; vec2 n=vec2(-e.y,e.x); float sg=dot(w,n)<0.?-1.:1.;
      bool past=(i==0&&k<0.)||(i==23&&k>1.);
      a.along=mix(uPts[i].z,uPts[i+1].z,past?k:c); a.across=past?dot(w,n)/sqrt(l2):sg*sqrt(d);
      a.dir=normalize(mix(uTan[i],uTan[i+1],c)); }
  }
  uDist=sqrt(best);
  if(a.along>=0.&&a.along<=a.len){ // round the corners: slices between the smooth tangents instead of straight pieces
    float near=max(best*1.7,1e-10);
    for(int i=0;i<24;i++){
      vec2 s=uPts[i].xy, e=uPts[i+1].xy; float g0=dot(p-s,uTan[i]), g1=dot(p-e,uTan[i+1]);
      if(g0<0.||g1>0.) continue;
      float k=g0/max(g0-g1,1e-9); vec2 r=p-mix(s,e,k), T=normalize(mix(uTan[i],uTan[i+1],k)); float d=dot(r,r);
      if(d<near){ near=d; a.along=mix(uPts[i].z,uPts[i+1].z,k); a.across=(dot(r,vec2(-T.y,T.x))<0.?-1.:1.)*sqrt(d); a.dir=T; }
    }
  }
  a.across/=uFat; a.t=a.along/a.len; return a;
}

#line 1
// What makes the real thing look real:
// 1. Shape: straight short runs with sudden kinks, big bends and small ones together; never a smooth wave.
// 2. Branches point forward (about 16 degrees off in studies, 24-48 here so they show), get thinner and fork again; the main channel is brightest.
// 3. Colour: white-hot thread, a thin coloured sheath, then a wide dim halo that lights whatever is near it.
// 4. Time: a faint leader grows root to tip, the whole channel fires, re-fires 2-3 times unevenly, then cools;
//    the re-fires run down the main channel only, so the branches die first (weather.gov, dart leaders).
// 5. Tip: the channel splits into thin fingers with a small hot spot where it lands.
// Own code; the idea of adding kinks at several sizes is plain midpoint displacement. No noise calls, no picture reads.

float lightning_linear(float x, float s) {
    float i = floor(x);
    return mix(hash(i + s), hash(i + 1.0 + s), x - i) - 0.5;
}

float lightning_smooth(float x, float s) {
    float i = floor(x), f = x - i;
    return mix(hash(i + s), hash(i + 1.0 + s), f * f * (3.0 - 2.0 * f)) - 0.5;
}

// a bolt that is always there sways slowly from side to side; a strike only trembles
float lightning_sway = 0.0;
float lightning_dance(float i, float s, float speed) {
    return lightning_sway * (0.42 * sin(TAU * (uT * speed + hash(s + 4.4) - i * 0.045))
                           + 0.20 * sin(TAU * (uT * speed * 2.0 + hash(s + 8.1) - i * 0.13)));
}

// one corner of the jagged line: x = way along it, y = sideways; corner 0 sits on the root, corner `last` on the tip
vec2 lightning_node(float i, float gap, float amp, float s, float last, float speed) {
    float pin = min(i * 0.3, 1.0) * clamp((last - i) * 0.22, 0.0, 1.0);
    float side = 1.5 * lightning_linear(i * 0.13, s) + 0.75 * lightning_linear(i * 0.37, s + 31.7);
    float h = hash(i * 1.37 + s + 63.1);
    side += 0.34 * (h - 0.5);
    side += 0.06 * sin(TAU * (uT * speed * (1.0 + floor(h * 2.0)) + h * 7.0));
    side += lightning_dance(i, s, speed);
    float push = (i > 0.5) ? 0.55 * (hash(i * 2.11 + s + 17.9) - 0.5) : 0.0;
    return vec2((i + push) * gap, side * amp * pin);
}

// distance to a jagged line of n runs; y = how far along it (0..1)
vec2 lightning_line(vec2 q, float n, float gap, float amp, float s, float last, float speed) {
    float c = clamp(floor(q.x / gap), 0.0, n - 1.0);
    float first = max(c - 2.0, 0.0);
    vec2 a = lightning_node(first, gap, amp, s, last, speed);
    vec2 best = vec2(1e3, 0.0);
    for (int k = 0; k < 5; k++) {
        float i = first + float(k);
        if (i > n - 0.5) break;
        vec2 b = lightning_node(i + 1.0, gap, amp, s, last, speed);
        vec2 ab = b - a, aq = q - a;
        float h = clamp(dot(aq, ab) / dot(ab, ab), 0.0, 1.0);
        float d = length(aq - ab * h);
        if (d < best.x) best = vec2(d, (i + h) / n);
        a = b;
    }
    return best;
}

// x = thread, y = sheath
vec2 lightning_light(float d, float w, float g) {
    float core = exp(-pow(d / w, 2.0));
    float sheath = 1.0 / (1.0 + pow(d / (w * 1.7), 2.0));
    sheath *= 1.0 - smoothstep(0.15, 1.0, d / g);
    return vec2(core, sheath);
}

vec2 lightning_warp(vec2 p, Path a) { return vec2(0.0); }

vec4 lightning_paint(vec2 p, Path a, vec3 pic) {
    float L = max(a.len, 0.01);
    float past = max(max(-a.along, a.along - L), 0.0);
    float away = length(vec2(past, a.across));
    float reach = 1.05 * L;
    if (away > reach) return vec4(0.0);

    float speed = clamp(floor(a.dial[2] + 0.5), 1.0, 3.0);
    float tempo = 0.25 + 0.25 * speed + 0.0625 * speed * speed;
    float grow = 0.15 / tempo;
    bool hurried = speed > 2.5;
    speed *= uPace.x;

    // --- when: every arrow strikes on the same 8 uneven slots of the loop, so more arrows never
    // means more flashes a second (WCAG 2.3.1: at most three) ---
    float strikes = clamp(floor(a.dial[4] + 0.5), 0.0, 5.0);
    bool stays = strikes < 0.5;
    if (!stays) strikes = clamp(strikes, 1.0, max(1.0, min(floor(uPace.y * 1.25 + 0.01), floor(max(6.0, uPace.y * 1.5) / uCrowd)))); // a short loop keeps to three flashes a second
    lightning_sway = stays ? 1.0 : 0.0;
    float pace = 8.0 / max(strikes, 1.0);
    float beat = floor(a.seed); // side bolts share it with their main bolt, so they strike together
    float shift = hash(beat + 3.3);
    float since = 2.0, strike = 0.0;
    for (int k = 0; k < 5; k++) {
        float fk = float(k);
        if (fk > strikes - 0.5) break;
        float slot = mod(floor((fk + shift) * pace + hash(beat + fk * 7.0 + 5.1) * max(pace - 1.5, 0.0)), 8.0);
        float ago = fract(uT - (slot + 0.25 * hash(slot + 71.0)) / 8.0 + grow / uPace.y);
        if (ago < since) { since = ago; strike = fk; }
    }
    float secs = since * uPace.y;
    float before = mod(strike - 1.0 + strikes, max(strikes, 1.0));

    float lead = clamp(secs / grow, 0.0, 1.0);
    float front = L * 1.25 * lead * lead * (1.4 - 0.4 * lead);
    bool fresh = a.along < front || lead >= 1.0;
    float shape = a.seed * 3.17 + 41.3 * (fresh ? strike : before);

    float hs = hash(shape + 9.0);
    float t1 = (secs - grow) * tempo, t2 = t1 - 0.10 - 0.05 * hs, t3 = t2 - 0.17 - 0.12 * hs;
    float first = step(0.0, t1) * exp(-max(t1, 0.0) * 9.0);
    float fire = step(0.0, t1) * exp(-max(t1, 0.0) * 13.0)
               + step(0.0, t2) * exp(-max(t2, 0.0) * 11.0) * 0.6
               + step(0.0, t3) * exp(-max(t3, 0.0) * 6.0) * 0.8;
    float glowing = step(0.0, t1) * exp(-max(t1, 0.0) * 1.7);
    float flash = smoothstep(0.0, 0.05, t1) * exp(-max(t1, 0.0) * 4.0) / uCrowd; // bolts that strike in turns must not add up to more than three flashes a second

    float idle = 0.52 + 0.05 * sin(TAU * (uT * speed * 2.0 + hs)) + 0.03 * sin(TAU * (uT * speed * 3.0 + hs * 5.0));
    float bead = fract(uT * speed * 2.0 + hash(a.seed + 1.7));
    float crawl = exp(-pow((a.t - bead * 1.5 + 0.2) * 7.0, 2.0));
    float hot = idle + 0.30 * crawl + 0.35 * glowing + fire;
    float hotBranch = idle * 0.80 + 0.20 * crawl + 0.40 * glowing + 1.10 * first + 0.15 * fire;
    if (stays) {
        float pulse = 0.5 - 0.5 * cos(TAU * (uT * speed + shift));
        pulse *= pulse;
        hot = 0.72 + 0.55 * pulse + 0.25 * crawl + 0.4 * (idle - 0.52);
        hotBranch = 0.50 + 0.50 * pulse + 0.20 * crawl;
        flash = 0.10 + 0.30 * pulse;
    }
    float gate = 1.0;
    if (lead < 1.0) {
        float edge = abs(a.along - front) / (0.10 * L);
        gate = smoothstep(0.0, 0.6, edge);
        hot = fresh ? 0.6 + 0.9 * exp(-edge * edge) : idle;
        hotBranch = fresh ? 0.45 : idle * 0.80;
    }

    // --- where: the main channel ---
    float n = floor(9.0 + 34.0 * min(L, 1.2));
    float gap = L / n;
    float amp = a.width * 0.62 * a.dial[3];
    vec2 q = vec2(a.along, a.across);
    float thick = max(a.width * 0.024 * a.dial[0], 0.0007);
    float sheathReach = gap * 1.9;

    vec2 m = lightning_line(q, n, gap, amp, shape, n, speed);
    float ends = smoothstep(-0.02, 0.10, m.y) * (1.0 - smoothstep(0.80, 1.0, m.y));
    float w = max(thick * mix(1.0, 0.6, m.y) * (0.3 + 0.7 * ends) * (0.55 + 0.45 * min(hot, 1.0)), 0.0009);
    vec2 lit = lightning_light(m.x, w, sheathReach) * hot * (0.6 + 0.4 * ends);

    // --- side branches, each with one smaller fork ---
    float count = floor(a.dial[1] + 0.5);
    count = min(count, floor(count * (0.55 + 1.5 * L) + 0.5));
    float flip = hash(shape + 2.2) < 0.5 ? -1.0 : 1.0;
    for (int k = 0; k < 8; k++) {
        float fk = float(k);
        if (fk > count - 0.5) break;
        float r1 = hash(shape + fk * 5.3 + 11.0), r2 = hash(shape + fk * 3.9 + 23.0), r3 = hash(shape + fk * 7.7 + 37.0);
        float at = floor(n * (0.10 + 0.80 * (fk + 0.8 * r1) / count)) + 1.0;
        vec2 o = lightning_node(at, gap, amp, shape, n, speed);
        float side = (r3 < 0.25 ? -1.0 : 1.0) * flip * (mod(fk, 2.0) < 0.5 ? 1.0 : -1.0);
        float ang = side * (0.42 + 0.42 * r2);
        float bl = L * (0.19 + 0.30 * r3 * r3 + 0.07 * r1) * (1.0 - 0.45 * at / n);
        if (fk > count - 1.5) {
            at = floor(n * 0.82);
            o = lightning_node(at, gap, amp, shape, n, speed);
            ang = side * (0.36 + 0.30 * r2);
            bl = L * (0.13 + 0.07 * r1);
        }
        bl = min(bl * (0.55 + 0.125 * a.dial[1]), 0.55 * L);
        vec2 d = q - o;
        if (dot(d, d) > bl * bl * 1.7) continue;
        float cs = cos(ang), sn = sin(ang);
        vec2 b = vec2(cs * d.x + sn * d.y, cs * d.y - sn * d.x);
        float bg = gap * 0.8, bn = max(floor(bl / bg), 3.0), bs = shape + fk * 13.7 + 101.0;
        float ba = min(amp * 0.6, bl * 0.28);
        vec2 e = lightning_line(b, bn, bg, ba, bs, 1e3, speed);
        float fade = 1.0 - e.y;
        lit += lightning_light(e.x, max(thick * (0.52 + 0.035 * a.dial[1]) * (0.35 + 0.65 * fade), 0.0008), sheathReach * 0.7) * hotBranch * (0.2 + 0.8 * fade);

        float fa = floor(bn * (0.3 + 0.3 * r1));
        vec2 c = b - lightning_node(fa, bg, ba, bs, 1e3, speed);
        float a2 = (r1 < 0.5 ? -1.0 : 1.0) * (0.36 + 0.36 * r2);
        cs = cos(a2); sn = sin(a2);
        c = vec2(cs * c.x + sn * c.y, cs * c.y - sn * c.x);
        float fn = max(floor(bn * 0.5), 2.0);
        e = lightning_line(c, fn, bg * 0.8, ba * 0.6, bs + 57.0, 1e3, speed);
        fade = 1.0 - e.y;
        lit += lightning_light(e.x, max(thick * 0.36, 0.0007), sheathReach * 0.5) * hotBranch * fade * 0.7;
    }

    lit *= gate;

    // --- light in the air and on the scene ---
    float mid = (1.5 * lightning_smooth(clamp(a.along, 0.0, L) / gap * 0.13, shape) + lightning_dance(clamp(a.along, 0.0, L) / gap, shape, speed)) * amp * clamp(a.along / gap * 0.3, 0.0, 1.0) * clamp((L - a.along) / gap * 0.22, 0.0, 1.0);
    float hd = length(vec2(past, a.across - mid));
    float halo = gate * exp(-hd / (L * (0.05 + 0.035 * a.dial[6])));
    float room = 1.0 - smoothstep(0.0, 0.8 * L, away);
    float power = 0.30 * idle + 0.85 * flash;

    vec2 tipAt = q - lightning_node(n, gap, amp, shape, n, speed);
    float land = exp(-dot(tipAt, tipAt) / pow(0.022 * L + thick, 2.0)) * (0.06 * idle + 0.8 * flash + 0.5 * fire);

    float shine = min(a.dial[5], hurried ? 1.0 : 2.0) * 0.85 * flash + 0.06 * idle;
    vec3 white = mix(a.mid, a.core, 0.45 + 0.55 * smoothstep(0.2, 0.9, lit.x));
    vec3 rgb = white * lit.x * 1.5
             + mix(a.edge, a.mid, 0.7) * lit.y * (0.5 + 0.75 * a.dial[6])
             + a.edge * halo * power * 0.75 * a.dial[6]
             + mix(a.mid, a.core, 0.5) * land
             + (pic * mix(a.mid, vec3(1.0), 0.35) * 1.4 + a.edge * 0.10) * room * room * shine;

    float edge = 1.0 - smoothstep(0.70, 1.0, away / reach);
    float shade = clamp(0.30 * halo * min(hot, 1.0), 0.0, 0.3);
    return vec4(rgb * edge, shade * edge);
}

vec3 lit(vec2 p){ return picture(p)*min(1.,1.+uTone); } // a dark effect casts no light on the picture around it
vec4 toned(vec4 c){ c=clamp(c,0.,1.); if(uTone<0.){ float m=max(c.r,max(c.g,c.b)), body=smoothstep(.35,.8,m); c.a=max(c.a,body*-uTone); c.rgb*=mix(1.,.14*body,-uTone); /* only the body turns to ink, its faint glow just goes */ } else c.rgb=min(c.rgb*(1.+1.3*uTone),1.); return c; }
vec4 tonedPlace(vec4 c, vec3 pic, float here){ c=clamp(c,0.,1.); if(uTone<0.){ float q=1.+.6*uTone*here; c.a=1.-(1.-c.a)*q; c.rgb*=q; } else c.rgb+=(1.-c.rgb)*pic*.7*uTone*here; return c; }
vec4 finish(vec4 c, vec2 p){ c*=uGain*erased(p).y; if(uBehind>.5) c*=smoothstep(-.002,.004,subject(p)); return clamp(c,0.,1.); }
void main(){ Path a=makePath(vP); if(uDist>uArrow.w){ oC=vec4(0.); return; } oC=finish(toned(lightning_paint(vP,a,lit(vP))),vP); }