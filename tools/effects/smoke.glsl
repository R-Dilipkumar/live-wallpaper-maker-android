//{"id":"smoke","name":"Smoke","dials":[{"name":"Thickness","min":0.3,"max":2.4,"value":0.85},{"name":"Density","min":0.15,"max":1,"value":0.7,"main":1},{"name":"Curl","min":0,"max":2,"value":0.7,"in":"Move","main":1},{"name":"Spread at the end","min":0.1,"max":2,"value":1,"in":"Move"},{"name":"Break up","min":0,"max":1,"value":0.5},{"name":"Light and shade","min":0,"max":1,"value":0.6},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1}],"colors":["#f4f6fa","#7c8696","#b9c4d4"],"palettes":[["#f4f6fa","#7c8696","#b9c4d4"],["#857a75","#1f1b1d","#4a3f3c"],["#ffc4f4","#5a2fc0","#35c8ff"],["#ffe0a8","#b8482a","#ff9a5c"],["#dcffd0","#1f7a55","#8dffb0"]],"styles":[{"name":"Mist","dials":[1.1,0.35,0.6,1.3,0.3,0.35,1],"colors":["#ffffff","#a9b6c8","#dbe6f2"]},{"name":"Fire smoke","dials":[1.15,0.9,0.8,1.2,0.3,0.7,1],"colors":["#857a75","#1f1b1d","#4a3f3c"]},{"name":"Incense","dials":[0.4,0.5,1.7,0.45,0.55,0.6,1],"colors":["#f3f6ff","#8c98b4","#c4d2ee"]},{"name":"Magic","dials":[0.9,0.7,1.2,1.1,0.55,0.55,1],"colors":["#ffc4f4","#5a2fc0","#35c8ff"]}],"example":[[[0.13,0.9],[0.135,0.74],[0.125,0.58],[0.13,0.4]],[[0.9,0.87],[0.89,0.78],[0.895,0.68],[0.89,0.58]]],"lay":"lanes","fill":5,"dir":-90}
// What makes smoke look real:
// 1. Shape: a narrow dense stream at the source that widens as it goes; the eddies grow with it.
// 2. Colour: low contrast, one dominant size of soft billow, and no colour of its own. The side facing the light is bright, the far side and the thick core are in shade, thin parts let the picture through.
// 3. Motion: the middle runs faster than the edges, small curls ride on big ones and turn as they travel, the whole stream sways.
// 4. Edges: see-through and feathered, never an outline; only a few crisp lines where a curl folds over.
// 5. Tip: it does not stop, it is eaten away from the thin places until only wisps are left.
// Ideas (no code copied): flow noise, Perlin & Neyret 2001; domain warping, iquilezles.org/articles/warp. Notes: research/effects/smoke.md. Noise: psrdnoise2 (MIT, Gustavson & McEwan).

vec2 smoke_warp(vec2 p, Path a) { return vec2(0.0); }

float smoke_lum(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }

float smoke_sat(float x) { return clamp(x, 0.0, 1.0); }

// 1 / radius of the circle that touches the arrow here and passes through the point at d
float smoke_bend(vec2 d, vec2 side, float len) { return 2.0 * dot(d, side) / (dot(d, d) + 0.004 * len * len); }

// curls that roll along both edges of the stream: each turns the smoke around its own centre
vec3 smoke_roll(vec2 q, float drift, float cells, float halfWide, float power, float ph) {
    float total = 0.0, first = floor(q.x - drift);
    float size = min(0.95, 0.30 + 0.75 * halfWide);
    for (int i = -1; i <= 1; i++) {
        float k = first + float(i);
        float id = mod(k, cells);
        float up = mod(id, 2.0) < 0.5 ? 1.0 : -1.0;
        float h = hash(id + ph);
        vec2 c = vec2(k + 0.35 + 0.30 * h + drift, up * halfWide * (0.45 + 0.25 * h));
        vec2 e = q - c;
        float m = max(1.0 - dot(e, e) / (size * size), 0.0);
        float ang = up * power * (0.7 + 0.6 * h) * m * m;
        float co = cos(ang), si = sin(ang);
        q = c + vec2(co * e.x - si * e.y, si * e.x + co * e.y);
        total += ang;
    }
    return vec3(q, total);
}

vec4 smoke_paint(vec2 p, Path a, vec3 pic) {
    float t = a.t;
    float size = a.dial[0], density = a.dial[1], curl = a.dial[2], spread = a.dial[3], breakup = a.dial[4], relief = a.dial[5], rounds = a.dial[6];
    if (t > 1.16 || t < -0.30) return vec4(0.0);
    float tc = max(t, 0.0);
    float little = 1.0 - smoothstep(0.08, 0.45, a.len);
    float w = a.width * (0.40 * size + 1.70 * spread * mix(1.0, size, 0.35) * pow(tc, 0.85)) * (1.0 + 0.45 * little);
    // on the inside of a bend the arrow's own space folds over, so the smoke thins out before that line
    vec2 side = vec2(-a.dir.y, a.dir.x);
    vec2 near = p - side * a.across;
    float bendA = smoke_bend(a.root - near, side, a.len), bendB = smoke_bend(a.tip - near, side, a.len);
    float inside = a.across * (abs(bendA) > abs(bendB) ? bendA : bendB);
    float fold = 1.0 - smoothstep(0.06, 0.42, inside);
    w /= sqrt(1.0 + pow(w / (0.7 * a.len), 2.0));
    if (abs(a.across) > 2.35 * w) return vec4(0.0);

    float off = length(vec2(a.across, max(a.along - a.len, 0.0) + min(a.along, 0.0))) / a.len;
    if (off > 1.08) return vec4(0.0);

    float ph = a.seed * 1.7;
    float cells = floor(2.5 + 1.6 * smoothstep(0.1, 0.8, a.len));
    // the scroll eases in and out a little, so the push is not a conveyor belt
    float go = rounds * uT + 0.035 * sin(TAU * rounds * uT + ph);

    float u = cells * log(1.0 + 1.3 * max(t, -0.3)) / log(2.3);
    float du = cells * 1.3 / (log(2.3) * (1.0 + 1.3 * tc)); // cells per arrow length here

    float sway = tc * (0.25 + 0.75 * curl) * (0.38 * sin(TAU * (u / cells - go) + ph) + 0.20 * sin(TAU * (2.0 * u / cells - 2.0 * go) + ph * 2.3));
    float across = du * 1.15 / a.len; // cells per unit sideways
    vec3 roll = smoke_roll(vec2(u, (a.across - sway * w) * across), cells * go, cells, w * across, 1.5 * curl * smoothstep(0.02, 0.45, t), ph);
    float r = roll.y / (w * across) + 0.2 * clamp((abs(bendA) > abs(bendB) ? bendA : bendB) * w, -1.0, 1.0); // swings wide in a bend
    float cap = min(a.along, 0.0) / (0.5 * a.width * size);
    float rad = sqrt(r * r + cap * cap);

    vec2 q = vec2(roll.x + 0.30 * min(r * r, 4.0), roll.y);
    float turn = TAU * rounds * uT;

    vec2 g1, g2, g3, g4;
    vec2 q1 = q - vec2(cells * go, 0.0);
    float bent = 0.25 + 0.30 * min(curl, 1.0);
    float n1 = psrdnoise(q1 + vec2(0.0, ph), vec2(cells, 0.0), turn + ph, g1);
    vec2 c1 = vec2(g1.y, -g1.x);
    vec2 q2 = 2.0 * q1 + bent * (0.12 * c1 - 0.03 * g1);
    float n2 = psrdnoise(q2 + vec2(0.0, ph * 1.3), vec2(2.0 * cells, 0.0), turn + ph * 2.0, g2);
    vec2 c2 = vec2(g2.y, -g2.x);
    vec2 q3 = 4.0 * q1 + bent * (0.22 * c1 + 0.12 * c2 - 0.04 * g2);
    float n3 = psrdnoise(q3 + vec2(0.0, ph * 1.9), vec2(4.0 * cells, 0.0), 2.0 * turn + ph * 3.0, g3);
    vec2 c3 = vec2(g3.y, -g3.x);
    vec2 q4 = 8.0 * q1 + bent * (0.42 * c1 + 0.23 * c2 + 0.11 * c3);
    float n4 = psrdnoise(q4 + vec2(0.0, ph * 2.7), vec2(8.0 * cells, 0.0), 3.0 * turn + ph * 4.0, g4);

    float big = smoothstep(0.10, 0.55, a.len);
    float fine = (1.0 - 0.6 * little) * mix(1.0, 0.35, smoothstep(0.0, 0.8, t));
    float n = 0.68 * n1 + 0.27 * n2 + 0.10 * fine * n3 + 0.04 * big * fine * n4;

    float env = 1.0 - smoothstep(0.0, 1.45, rad);
    float fade = smoothstep(1.15, mix(0.80, 0.10, breakup), t) * mix(1.0, 0.45, tc / 1.16) * smoothstep(-0.10, 0.14, t) * smoothstep(1.06, 0.75, off);
    float eat = mix(0.12, 0.27 + 0.62 * breakup + 0.24 * breakup * breakup, smoothstep(0.0, 0.9, t));
    float d = env * (1.05 + n * (0.55 + 0.9 * tc)) - eat * (1.0 - env * 0.55) * (0.75 - n);
    float veil = env * env * (0.30 + 0.10 * little + 0.22 * n1 + 0.10 * n2) * smoothstep(0.0, 0.25, t);
    d = smoke_sat(d);
    d = d * d * 1.40 / (d + 0.40);
    d = (d + veil * (1.0 - d)) * fade * smoothstep(2.3, 1.8, abs(a.across) / w) * fold;
    if (d <= 0.0) return vec4(0.0);

    float sheet = 1.0 - abs(0.75 * n2 + 0.35 * n3);
    sheet = sheet * sheet * sheet * fine * smoothstep(0.1, 0.7, n1);

    // light: a few far-apart looks at the scene, the same for the whole arrow
    vec2 mid = 0.5 * (a.root + a.tip);
    float reach = 0.22 + 0.35 * a.len;
    vec3 sU = picture(mid + vec2(0.0, -reach)), sD = picture(mid + vec2(0.0, reach));
    vec3 sL = picture(mid + vec2(-reach, -0.5 * reach)), sR = picture(mid + vec2(reach, -0.5 * reach));
    vec3 scene = 0.25 * (sU + sD + sL + sR);
    vec2 toLight = vec2(smoke_lum(sR) - smoke_lum(sL), smoke_lum(sD) - smoke_lum(sU)) * 4.0 + vec2(-0.15, -0.5);
    toLight = normalize(toLight);
    vec2 grad = 0.80 * g1 + 0.32 * g2 + 0.09 * fine * g3 + 0.03 * big * fine * g4;
    vec2 slope = grad * 0.24 - vec2(0.0, 1.0 * r);
    float co = cos(roll.z), si = sin(roll.z);
    slope = vec2(co * slope.x + si * slope.y, co * slope.y - si * slope.x);
    vec2 slopeP = a.dir * slope.x + side * slope.y;
    float lit = 0.5 - 0.5 * dot(slopeP, toLight) / sqrt(0.80 + dot(slopeP, slopeP));

    float level = smoke_lum(scene);
    vec4 lum = vec4(smoke_lum(sU), smoke_lum(sD), smoke_lum(sL), smoke_lum(sR)) + 0.02;
    lum *= lum * (1.0 + 4.0 * max(vec4(sU.r - sU.b, sD.r - sD.b, sL.r - sL.b, sR.r - sR.b), 0.0)); // warm light counts more
    vec3 lamp = (sU * lum.x + sD * lum.y + sL * lum.z + sR * lum.w) / dot(lum, vec4(1.0));
    lamp.g = min(lamp.g, mix(lamp.r, lamp.b, 0.35)); // grass is green, the light on it is not
    lamp = mix(vec3(1.0), min(lamp / max(smoke_lum(lamp), 0.08), vec3(1.6)), 0.45);
    vec3 tint = mix(vec3(1.0), min(scene / max(level, 0.08), vec3(1.8)), 0.24);
    vec3 shade = a.mid * tint * (0.52 + 0.75 * level);
    vec3 bright = a.core * lamp * (0.88 + 0.35 * level);
    lit = smoothstep(0.12, 0.9, 0.62 + (lit - 0.62) * (0.15 + 1.4 * relief));
    vec3 col = mix(shade, bright, lit);
    vec3 wisp = a.edge * tint * (0.62 + 0.50 * level) * (0.8 + 0.3 * lit);
    col = mix(wisp, col, smoothstep(0.0, 0.85, d));
    col += a.core * 0.06 * sheet * (1.0 - 0.5 * d);

    float alpha = 1.0 - exp(-d * (2.4 + 0.9 * sheet) * 2.45 * density);
    alpha *= mix(0.94, 0.80, tc) * (1.0 - 0.18 * little);
    return vec4(min(col, vec3(1.0)) * alpha, alpha);
}
