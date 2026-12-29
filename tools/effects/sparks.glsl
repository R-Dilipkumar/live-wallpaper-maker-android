//{"id":"sparks","name":"Sparks","example":[[[0.26,0.875],[0.52,0.72],[0.88,0.655]],[[0.26,0.875],[0.17,0.77],[0.05,0.7]]],"dials":[{"name":"How many sparks","min":0,"max":1,"value":0.75,"main":1},{"name":"Spark size","min":0,"max":1,"value":0.55},{"name":"Spread","min":0,"max":1,"value":0.55,"in":"Move"},{"name":"Gravity","min":-0.4,"max":1,"value":0.5,"in":"Move","main":1},{"name":"Trail length","min":0,"max":1,"value":0.55},{"name":"Lifetime","min":0,"max":1,"value":0.75,"in":"Move"},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1}],"colors":["#fff3dc","#ff8a2a","#b3200a"],"palettes":[["#fff3dc","#ff8a2a","#b3200a"],["#f2faff","#4aa8ff","#1b3fd6"],["#f6ffe6","#5dff7a","#0b8f5a"],["#fff0ff","#d06bff","#5a1fd0"],["#fffbe0","#ffd24a","#e0408a"]],"styles":[{"name":"Grinder","dials":[0.8,0.45,0.3,0.35,0.65,0.65,2],"colors":["#fff6e0","#ffa030","#c2300a"]},{"name":"Welding","dials":[1,0.35,0.85,0.7,0.3,0.45,2],"colors":["#ffffff","#8cc8ff","#ff7a2a"]},{"name":"Embers","dials":[0.5,0.66,0.62,-0.35,0.08,1,1],"colors":["#ffe2a8","#ff7a1e","#a81408"]},{"name":"Magic","dials":[0.6,0.65,0.7,0.15,0.9,0.8,1],"colors":["#fff4ff","#c77bff","#3a6bff"]}],"reach":1.6,"lay":"lanes","fill":5,"dir":-70}
// What makes real sparks look real:
// 1. Shape: hair-thin streaks, long while fast and shrinking to a round dot once slow; many tiny, a few big.
// 2. Colour: white-hot head, then the flame colour, then deep dark red just before it goes out; the tail is cooler than the head.
// 3. Motion: thrown out at once, air drag eats the speed early, then gravity takes over and the path bends down.
// 4. Tip: no common end line; each one dies at its own distance, and some big ones burst into a small star.
// 5. Timing: they come in uneven flurries, never evenly, and the hot root throws light on what is around it.
// Research, methods and dial notes: research/effects/sparks.md
// Own code: closed-form ballistics. Each step below is one moment of throwing with a whole fan of sparks in it,
// so a dozen steps draw hundreds of sparks.

const float SPARKS_DRAG = 2.7;
const float SPARKS_FULL = 0.93279; // 1 - exp(-SPARKS_DRAG)

float sparks_ease(float age) { return (1.0 - exp(-SPARKS_DRAG * age)) / SPARKS_FULL; }
float sparks_age(float share) { return -log(1.0 - clamp(share, 0.0, 0.999) * SPARKS_FULL) / SPARKS_DRAG; }

// place of a spark in arrow space; g = gravity split over (along, across)
vec2 sparks_at(float age, float reach, float slope, float mouth, vec2 g) {
  float s = reach * sparks_ease(age);
  return vec2(s, slope * (s + mouth)) + g * age * age;
}

// heat 1 = just thrown, 0 = gone
vec3 sparks_heat(Path a, float heat) {
  vec3 c = mix(a.edge * 0.75, a.mid, smoothstep(0.05, 0.45, heat));
  return mix(c, a.core, 0.9 * smoothstep(0.55, 1.0, heat));
}

// x = distance to the streak, y = 0 at the head, 1 at the tail
vec2 sparks_streak(vec2 q, vec2 head, vec2 tail) {
  vec2 e = tail - head, w = q - head;
  float f = clamp(dot(w, e) / max(dot(e, e), 1e-9), 0.0, 1.0);
  return vec2(length(w - e * f), f);
}

// the trail as two pieces, so a long one bends along the path
vec2 sparks_trail(vec2 q, float age, float back, float reach, float slope, float mouth, vec2 g) {
  vec2 head = sparks_at(age, reach, slope, mouth, g);
  vec2 mid = sparks_at(max(age - 0.5 * back, 0.0), reach, slope, mouth, g);
  vec2 tail = sparks_at(max(age - back, 0.0), reach, slope, mouth, g);
  vec2 one = sparks_streak(q, head, mid), two = sparks_streak(q, mid, tail);
  return one.x <= two.x ? vec2(one.x, 0.5 * one.y) : vec2(two.x, 0.5 + 0.5 * two.y);
}

vec2 sparks_warp(vec2 p, Path a) { return vec2(0.0); }

vec4 sparks_paint(vec2 p, Path a, vec3 pic) {
  float amount = a.dial[0], size = exp2((a.dial[1] - 0.5) * 3.2), spread = a.dial[2], fall = a.dial[3] * (1.0 + 0.5 * max(a.dial[3], 0.0));
  float trail = mix(0.006, 0.32, a.dial[4] * a.dial[4]), last = a.dial[5];

  vec2 n = vec2(-a.dir.y, a.dir.x);
  vec2 q = vec2(a.along, a.across);
  if (a.along <= 0.0)        { vec2 d = p - a.root; q = vec2(dot(d, a.dir), dot(d, n)); }
  else if (a.along >= a.len) { vec2 d = p - a.tip;  q = vec2(a.len + dot(d, a.dir), dot(d, n)); }
  float off = length(vec2(max(max(-q.x, q.x - a.len), 0.0), q.y)) / a.len;
  float limit = min(0.8 + 0.7 * max(abs(fall), spread), 1.5);
  float env = 1.0 - smoothstep(limit - 0.25, limit, off);
  if (env <= 0.0) return vec4(0.0);

  // arrow space stretches on the outside of a bend, so a bent arrow throws a tighter fan
  vec2 chord = a.tip - a.root;
  float taut = clamp(length(chord) / a.len, 0.0, 1.0);
  float straight = smoothstep(0.55, 1.0, taut);
  // on the inside it folds over at the centre of the bend: squeeze and fade the sparks before they get there
  float bend = 0.8 * a.len / max(sqrt(24.0 * (1.0 - taut)), 0.02);
  float side = dot(n, 0.5 * (a.root + a.tip) - (p - n * a.across));
  float inner = q.y * clamp(side / (0.06 * a.len), -1.0, 1.0) / bend;
  float open_air = (1.0 - smoothstep(0.55, 0.95, inner)) * (1.0 - smoothstep(0.8, 1.7, -inner));
  q.y /= 1.0 - 0.5 * clamp(inner, 0.0, 0.95);
  trail /= 1.0 + max(-inner, 0.0);
  float fan = min(mix(0.06, 1.8, spread * spread) * mix(0.5, 1.0, straight), mix(0.3, 1.8, straight));
  float mouth = 0.065 * a.len;
  float thin = (0.0014 + 0.0023 * a.len) * size;
  vec2 g = mix(0.57, 1.0, straight) * fall * a.len * vec2(a.dir.y, a.dir.x);
  float rounds = 1.0 + 2.0 * a.dial[6];
  float clock = uT * rounds;
  float fans = mix(8.0, 19.0, smoothstep(0.05, 0.7, a.len)) * 1.35 / max(pow(size, 0.6), 0.8);
  fans = max(floor(fans), 3.0);
  float crowd = mix(0.08, 1.35, amount * mix(0.6, 1.0, amount));
  float beat = 0.72 + 0.16 * sin(TAU * (clock + hash(a.seed))) + 0.12 * sin(TAU * (clock * 3.0 + hash(a.seed + 9.0)));
  vec3 light = vec3(0.0);
  float solid = 0.0;

  // the many small ones
  const float SLOTS = 17.0;
  const float SHUFFLE = 1.5 / SLOTS;
  for (int i = 0; i < 17; i++) {
    float fi = float(i);
    float at = clock + fi / SLOTS;
    float turn = mod(floor(at), rounds);
    float phase = fract(at) * (1.0 + SHUFFLE);
    float id = a.seed * 7.13 + fi * 17.31 + turn * 41.7;
    float flurry = crowd * mix(0.5, 1.0, hash(id + 3.7));
    float throwing = a.len * mix(0.55, 1.05, hash(id + 5.9));
    float ripple = hash(id + 7.7) * TAU;

    // which spark's path is this pixel on: guess the moment it was here, undo the fall, look again
    float seen = max(phase - 0.5 * SHUFFLE - 0.3 * trail, 0.0);
    float u = 0.0, reach = throwing;
    vec2 b = q;
    for (int k = 0; k < 2; k++) {
      b = q - g * seen * seen;
      float x = b.y / max(b.x + mouth, 0.3 * mouth) / fan;
      u = 2.0 * x / (1.0 + abs(x));
      reach = throwing * (0.9 + 0.3 * sin(u * 8.0 + ripple)) / sqrt(1.0 + 0.8 * x * x * fan * fan);
      seen = clamp(sparks_age(b.x / reach), max(phase - SHUFFLE - trail, 0.0), max(phase, 0.0));
    }
    b = q - g * seen * seen;
    float x1 = b.y / max(b.x + mouth, 0.3 * mouth) / fan;
    u = x1 / (1.0 + abs(x1)) + 0.5;
    float cell = floor(u * fans);
    if (cell < 0.0 || cell >= fans) continue;
    float inside = u * fans - cell;
    float h1 = hash(id + cell * 5.17 + 1.3);
    if (h1 > flurry) continue;
    float h2 = hash(id + cell * 9.71 + 2.9);
    float h3 = hash(id + cell * 3.37 + 6.1);
    float h4 = hash(id + cell * 7.93 + 8.3);

    float life = mix(mix(0.1, 0.75, last), mix(0.27, 1.0, sqrt(last)), h2);
    float age = phase - h3 * SHUFFLE;
    if (age <= 0.0 || age >= life) continue;
    float v = (cell + 0.3 + 0.4 * h4) / fans * 2.0 - 1.0;
    float x2 = v / (2.0 - abs(v));
    float slope = fan * x2;
    reach = throwing * (0.9 + 0.3 * sin(v * 8.0 + ripple)) / sqrt(1.0 + 0.8 * slope * slope);
    vec2 d = sparks_trail(q, age, trail * mix(0.6, 1.2, h4) * (1.0 - 0.5 * age), reach, slope, mouth, g);

    // near the root the fan is narrow, so the threads are finer there and don't cut each other
    float lane = 1.3 * fan / fans * (max(b.x, 0.0) + mouth);
    float r = min(thin * mix(0.7, 1.7, h4 * h4 * h4), 0.32 * lane);
    float faint = min(r / 0.0009, 1.0);
    r = max(r, 0.0009);
    float x = d.x / r;
    float shape = (exp(-x * x) + 0.17 * exp(-x * 0.45)) * mix(0.5, 1.0, faint);
    float heat = 1.0 - age / life;
    heat *= 0.7 + 0.3 * smoothstep(0.0, 0.1, age); // sparks heat up in flight, they don't start at their hottest
    float glow = shape * smoothstep(0.0, 0.12, heat) * smoothstep(0.0, 0.02, age);
    glow *= (1.0 - 0.95 * d.y) * smoothstep(0.0, 0.15, inside) * (1.0 - smoothstep(0.85, 1.0, inside));
    glow *= 0.8 + 0.2 * sin(age * 90.0 + h1 * TAU);
    light += sparks_heat(a, heat * (1.0 - 0.45 * d.y)) * glow * 1.7;
    solid += glow;
  }

  // the few big ones
  for (int i = 0; i < 7; i++) {
    float fi = float(i);
    float at = clock + (fi + 0.7 * hash(a.seed + fi * 3.1)) / 7.0;
    float turn = mod(floor(at), rounds);
    float id = a.seed * 3.77 + fi * 23.9 + turn * 57.3 + 400.0;
    float h1 = hash(id), h2 = hash(id + 1.7), h3 = hash(id + 4.3), h4 = hash(id + 6.7);
    float life = mix(mix(0.16, 0.8, last), mix(0.32, 1.0, sqrt(last)), h1);
    float age = fract(at);
    if (h4 > mix(0.25, 1.0, amount) || age >= life) continue;
    float slope = fan * 0.8 * (h3 * 2.0 - 1.0) * (0.4 + 0.6 * h1);
    float reach = a.len * mix(0.55, 1.2, h2) / sqrt(1.0 + 0.8 * slope * slope);
    vec2 d = sparks_trail(q, age, trail * 1.2 * (1.0 - 0.5 * age), reach, slope, mouth, g);
    float r = max(thin * mix(1.6, 2.9, h1 * h2) / max(pow(size, 0.45), 1.0), 0.0011);
    float close = i < 2 ? smoothstep(0.1, 0.5, a.len) : 0.0; // these two fly close to the viewer: bigger, softer, wide halo
    r *= 1.0 + 0.7 * close;
    float heat = 1.0 - age / life;
    float x = d.x / (r * (1.0 - 0.75 * d.y));
    float far = length(q - sparks_at(age, reach, slope, mouth, g));
    float halo = max(1.0 - far / (r * mix(11.0, 17.0, close)), 0.0);
    float shape = exp(-x * x) * (1.0 - 0.95 * d.y) * (1.0 - 0.25 * close) + mix(0.26, 0.42, close) * halo * halo * halo;
    float on = smoothstep(0.0, 0.15, heat) * smoothstep(0.0, 0.03, age);
    light += sparks_heat(a, heat * (0.9 - 0.45 * d.y) * mix(0.75, 1.0, exp(-0.5 * x * x)) + 0.08) * shape * on * 2.0;
    solid += shape * on;

    // iron sparks burst into a small star as they die
    if (h2 > 0.4 && heat < 0.2) {
      float open = 1.0 - heat / 0.2;
      vec2 w = q - sparks_at(age, reach, slope, mouth, g);
      float dist = length(w), wide = a.len * mix(0.025, 0.05, h1) * sqrt(open * size);
      float rays = 7.0;
      float ang = atan(w.y, w.x) / TAU * rays + h1 * 5.0;
      float ray = abs(fract(ang) - 0.5) * TAU / rays * dist / max(thin * 0.45 * (1.3 - open), 0.0007);
      float len1 = wide * (0.55 + 0.45 * hash(id + mod(floor(ang), rays) * 2.3)) + 1e-5;
      float star = exp(-ray * ray) * (1.0 - smoothstep(len1 * 0.5, len1, dist)) * smoothstep(len1 * open * 0.5 - 0.0005, len1 * open * 0.8, dist);
      light += sparks_heat(a, 1.0 - open * 0.6) * star * (1.0 - open) * 2.6;
    }
  }

  // hot root and the light it throws on the picture
  float hot = beat * mix(0.35, 1.3, amount) * mix(0.8, 1.2, a.dial[1]);
  vec2 ahead = chord / max(length(chord), 1e-4), from = (p - a.root) / a.len;
  vec2 c = vec2(dot(from, ahead) - 0.03, dot(from, vec2(-ahead.y, ahead.x)));
  float near = max(1.0 - length(c * vec2(c.x > 0.0 ? 2.2 : 5.0, 4.2)), 0.0);
  float wash = max(1.0 - length(c * vec2(c.x > 0.0 ? 1.1 : 1.9, 1.7)), 0.0);
  vec3 shine = a.mid * (near * near * near * 0.45 + wash * wash * wash * 0.16) * hot + pic * a.mid * wash * wash * hot * 1.4;

  light = max(light - 0.003, 0.0) * env * open_air + shine * env;
  // the hot metal covers what is behind it, so its colour also shows on a bright picture
  float cover = 0.75 * (1.0 - exp(-1.5 * max(solid - 0.02, 0.0))) * env * open_air;
  return vec4(1.0 - exp(-light * 1.6), cover);
}
