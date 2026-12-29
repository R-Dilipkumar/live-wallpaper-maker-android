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
// What makes a real flame look real:
// 1. Shape: a narrow root, a belly low down, then several pointed tongues; edges crisp low down, softer high up.
// 2. Colour: exposure, not paint. Thin gas at the edge shows the pure hue, thick gas burns out towards white.
// 3. Motion: tongues are born at the root, speed up and stretch as they rise, and sway in a travelling S-wave.
// 4. Tip: the cooler gas thins, necks and pinches off; loose licks rise a little further and die.
// 5. Scene: it lights what stands around it, unevenly in time, and the hot air above it bends the picture.
// Written for this project; the noise is psrdnoise2 (Gustavson and McEwan, MIT) from the bench.

float flame_big(Path a) { return smoothstep(0.08, 0.6, a.len); }

float flame_width(Path a) { return a.width * mix(1.3, 1.05, flame_big(a)) * a.dial[1]; }

// Rounds so far, running a little fast and slow within the loop.
float flame_time(Path a) {
  float w = TAU * uT * a.dial[6];
  return uT * a.dial[6] + 0.022 * sin(w + a.seed) + 0.011 * sin(2.0 * w + a.seed * 2.7);
}

// Distance across, squeezed on the inside of a bend. There the lines across the arrow meet at the middle
// of the bend; a tongue reaching that far would be cut, so it is pressed together before it gets there.
// Outside the bend it is pressed a little too: far out, the corners of the 17-point path show.
float flame_across(vec2 p, Path a) {
  vec2 chord = a.tip - a.root;
  float direct = length(chord), bend = clamp(1.0 - direct / a.len, 0.0, 1.0);
  if (bend < 0.004) return a.across;
  vec2 foot = p - vec2(-a.dir.y, a.dir.x) * a.across - a.root;
  float bulge = (chord.x * foot.y - chord.y * foot.x) / max(direct, 1e-4) / a.len;
  float outward = a.across * clamp(bulge / 0.04, -1.0, 1.0);
  float room = 0.55 * a.len / sqrt(24.0 * bend);
  return outward > 0.0 ? a.across * (1.0 + 0.4 * outward / room) : a.across / max(1.0 + outward / room, 0.02);
}

vec2 flame_warp(vec2 p, Path a) {
  float s = a.t / a.dial[0], u = flame_across(p, a) / flame_width(a);
  float zone = smoothstep(0.05, 0.6, s) * (1.0 - smoothstep(0.85, 1.15, s)) * (1.0 - smoothstep(0.5, 1.5, abs(u)));
  if (zone <= 0.0) return vec2(0.0);
  float w = TAU * uT * a.dial[6];
  vec2 g;
  float n = psrdnoise(vec2(u * 1.3 + a.seed, s * 4.0 - 8.0 * uT * a.dial[6]), vec2(0.0, 8.0), w, g);
  vec2 side = vec2(-a.dir.y, a.dir.x);
  return (side * n + a.dir * g.x * 0.12) * zone * mix(0.004, 0.014, a.dial[2]) * min(a.len, 0.8);
}

vec4 flame_paint(vec2 p, Path a, vec3 pic) {
  float s = a.t, tall = a.dial[0], wild = a.dial[2], many = a.dial[3], sharp = a.dial[4], power = a.dial[5];
  float big = flame_big(a), wide = flame_width(a), side = flame_across(p, a), u = side / wide;
  float away = s < 0.0 ? length(p - a.root) : s > 1.0 ? length(p - a.tip) : abs(a.across);
  float haloReach = mix(0.14, 0.62, power) * min(a.len, 0.9) + 0.5 * wide;
  if (away >= max(haloReach, max(2.0 * wide, 0.65 * a.len))) return vec4(0.0);

  float w = TAU * uT * a.dial[6], tm = flame_time(a);
  float breath = 0.5 * sin(w + a.seed * 1.3) + 0.3 * sin(2.0 * w + a.seed * 3.1) + 0.2 * sin(5.0 * w + a.seed * 5.7);
  float h = s / (tall * (1.0 + mix(0.03, 0.12, wild) * breath));
  vec3 coreL = a.core * a.core, midL = a.mid * a.mid, edgeL = a.edge * a.edge;
  vec3 light = vec3(0.0);
  float dens = 0.0;

  if (abs(u) < 2.0 && h > -0.12 && h < 1.15) {
    float up = max(h, 0.0), rise = pow(up + 0.03, 0.68);
    float ky = mix(1.7, 2.9, big);
    // Small flames flicker faster than big ones. Noise periods must be powers of two:
    // with 10, rounding inside the noise's mod() broke the loop at Speed 3.
    float tiles = a.len < 0.25 ? 16.0 : 8.0;
    vec2 g1, g2, g3;

    float n1 = psrdnoise(vec2(u * 0.45 + a.seed * 7.3, rise * ky * 0.75 - 4.0 * tm), vec2(0.0, 4.0), w + a.seed, g1);
    float swing = (sin(TAU * (h * 0.85 - 2.0 * tm) + a.seed) * 0.16 + n1 * 0.42) * mix(0.2, 2.1, wild);
    float q = u - swing * smoothstep(0.05, 0.9, h);

    vec2 c2 = vec2(q * mix(0.7, 1.05, big) * (0.55 + 0.27 * many) + a.seed * 3.7, rise * ky - tiles * tm);
    float n2 = psrdnoise(c2, vec2(0.0, tiles), w * 2.0 + a.seed, g2);
    vec2 c3 = c2 * vec2(2.3, 1.0) + vec2(5.2, 0.0) + g2 * 0.10;
    float n3 = psrdnoise(c3, vec2(0.0, tiles), -w * 2.0, g3);

    // Lobes across the width, one per tongue, only once the flame has left its belly.
    float lobe = -cos(3.14159 * many * (q + 1.0 + 0.10 * n1));
    float spike = 0.5 + 0.5 * lobe;
    lobe = mix(lobe, 2.0 * spike * spike * spike - 0.7, sharp);
    float split = smoothstep(0.12, 0.65, h) * smoothstep(0.5, 2.0, many);
    float taper = mix(0.45, 1.12, sharp) - 0.045 * many;
    float wid = sqrt(smoothstep(-0.10, 0.22, h)) * pow(max(1.0 - h, 0.0), taper);
    float rough = mix(0.10, 0.62, smoothstep(0.0, 0.75, h)) * mix(0.2, 1.75, wild);
    float turb = n2 + n3 * mix(0.22, 0.45, big) * mix(0.1, 1.45, sharp);
    float f = wid * 0.95 - abs(q) + turb * rough + split * (mix(0.16, 0.40, sharp) * lobe - 0.10) - 0.10 * h
      - 2.6 * smoothstep(0.82, 1.14, h) - 1.8 * smoothstep(1.2, 2.0, abs(u));

    float edgeSoft = mix(0.85, 0.04, sqrt(sharp)) + 0.16 * clamp(h, 0.0, 1.0);
    dens = smoothstep(0.0, edgeSoft, f);
    float body = clamp(f, 0.0, 1.2);
    float vein = 1.0 - abs(n3 + 0.35 * n2);
    float strand = mix(0.8, 0.22 + 1.2 * vein * vein, mix(0.45, 0.95, big) * mix(0.3, 1.0, wild));
    float cool = mix(1.0, 0.45, smoothstep(0.25, 1.0, h));
    float root = mix(0.35, 1.0, smoothstep(-0.05, 0.28, h));
    float e = dens * mix(0.55, 1.1, sharp) * (0.35 + 5.0 * body + 34.0 * body * body) * strand * cool * root;
    float heat = 1.0 - exp(-e * mix(0.045, 0.16, power));
    vec3 gas = mix(mix(edgeL, midL, smoothstep(0.06, 0.55, heat)), coreL, 0.92 * smoothstep(0.55, 1.0, heat));
    light = gas * smoothstep(-0.12, 0.35, heat) * dens;
    // Soot-free gas at the root of a warm flame burns blue.
    float warm = clamp(1.6 * (a.mid.r - a.mid.b), 0.0, 1.0);
    float blue = warm * (1.0 - smoothstep(-0.02, 0.07, h));
    light = mix(light, vec3(0.01, 0.05, 0.16) * dens, 0.5 * blue) * smoothstep(-0.09, 0.09, h);
    dens *= smoothstep(-0.05, 0.13, h);
    dens *= mix(0.88, 0.6, smoothstep(0.4, 1.0, h)) * root;
  }

  if (a.len > 0.2 && s > 0.0) {
    for (int i = 0; i < 5; i++) {
      float shown = smoothstep(0.0, 0.3, wild * 1.5 - float(i) * 0.24);
      if (shown <= 0.0) break;
      float k = float(i) + a.seed * 1.7, h1 = hash(k), h2 = hash(k + 31.7);
      float life = fract(uT * a.dial[6] * (h1 > 0.6 ? 2.0 : 1.0) + h2);
      float drift = (hash(k + 11.3) - 0.5) * (0.5 + 1.3 * life) + 0.18 * sin(TAU * (life * 1.5 + h1));
      float climb = 0.2 + 0.9 * life * (1.85 - 0.85 * life);
      vec2 e = vec2(side - drift * wide, a.along - a.len * tall * climb);
      float size = (0.0026 + 0.0024 * h1) * (0.6 + big);
      float spot = max(1.0 - length(e * vec2(1.0, 0.55)) / size, 0.0);
      float ember = 1.0 - exp(-spot * spot * 9.0 * sin(3.14159 * life) * shown);
      light += (1.0 - light) * mix(midL, coreL, 0.5 * ember) * ember;
    }
  }

  float halo = max(1.0 - away / haloReach, 0.0);
  halo *= halo * (0.85 + mix(0.05, 0.15, wild) * breath);
  vec3 lit = mix(midL, edgeL, 0.35) * halo * (0.03 + 1.7 * pic * pic) * power * 1.4;

  return vec4(sqrt(light + lit * (1.0 - light)), clamp(dens, 0.0, 1.0));
}

vec3 lit(vec2 p){ return picture(p)*min(1.,1.+uTone); } // a dark effect casts no light on the picture around it
vec4 toned(vec4 c){ c=clamp(c,0.,1.); if(uTone<0.){ float m=max(c.r,max(c.g,c.b)), body=smoothstep(.35,.8,m); c.a=max(c.a,body*-uTone); c.rgb*=mix(1.,.14*body,-uTone); /* only the body turns to ink, its faint glow just goes */ } else c.rgb=min(c.rgb*(1.+1.3*uTone),1.); return c; }
vec4 tonedPlace(vec4 c, vec3 pic, float here){ c=clamp(c,0.,1.); if(uTone<0.){ float q=1.+.6*uTone*here; c.a=1.-(1.-c.a)*q; c.rgb*=q; } else c.rgb+=(1.-c.rgb)*pic*.7*uTone*here; return c; }
vec4 finish(vec4 c, vec2 p){ c*=uGain*erased(p).y; if(uBehind>.5) c*=smoothstep(-.002,.004,subject(p)); return clamp(c,0.,1.); }
void main(){ Path a=makePath(vP); if(uDist>uArrow.w){ oC=vec4(0.); return; } oC=finish(toned(flame_paint(vP,a,lit(vP))),vP); }