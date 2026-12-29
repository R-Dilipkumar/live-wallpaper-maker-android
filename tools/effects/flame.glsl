//{"id":"flame","name":"Flame","example":[[[0.345,0.7],[0.262,0.872]],[[0.06,0.93],[0.05,0.8]],[[0.84,0.9],[0.82,0.76],[0.87,0.62]],[[0.95,0.93],[0.94,0.84]]],"dials":[{"name":"Height","min":0.5,"max":1.3,"value":1},{"name":"Thickness","min":0.4,"max":2,"value":1},{"name":"Wildness","min":0,"max":1,"value":0.5,"in":"Move","main":1},{"name":"Flame tongues","min":1,"max":6,"value":3,"step":1},{"name":"Sharpness","min":0,"max":1,"value":0.65},{"name":"Glow","min":0,"max":1,"value":0.6,"main":1},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1}],"colors":["#fff3ae","#ffa62b","#dc2a06"],"palettes":[["#fff3ae","#ffa62b","#dc2a06"],["#eafcff","#35a6ff","#1b3cff"],["#f4ffd6","#45ee62","#06804a"],["#ffe9ff","#b45cff","#5a1ad6"],["#fff8dc","#ffbe4a","#e8600c"]],"styles":[{"name":"Candle","dials":[0.95,0.8,0.06,1,0.4,0.6,1],"colors":["#fff8dc","#ffbe4a","#e8600c"]},{"name":"Bonfire","dials":[1.1,1.6,0.55,5,0.7,0.85,1],"colors":["#fff3ae","#ffa62b","#dc2a06"]},{"name":"Magic","dials":[1.1,1.1,0.75,4,0.35,1,1],"colors":["#f3e6ff","#a65bff","#2b3dff"]},{"name":"Torch in wind","dials":[1.25,0.85,1,3,0.95,0.6,2],"colors":["#ffedb0","#ff7a1c","#b81a04"]}],"exampleShape":[{"mode":"row","n":7,"angle":-80,"size":0.8,"vary":0.5}],"lay":"lanes","fill":10,"dir":-90}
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
