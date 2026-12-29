//{"id":"lightning","name":"Lightning","example":[[[0.62,0.04],[0.5,0.3],[0.42,0.62]]],"dials":[{"name":"Thickness","min":0.4,"max":2.6,"value":1,"main":1},{"name":"Branches","min":0,"max":8,"value":5,"step":1,"main":1},{"name":"Speed","min":1,"max":3,"value":2,"step":1,"in":"Move","main":1},{"name":"Jaggedness","min":0.15,"max":2,"value":1},{"name":"How often","min":0,"max":5,"value":2,"step":1,"in":"Move","main":1,"labels":["Always there","Once","Twice","3 times","4 times","5 times"]},{"name":"Flash","min":0,"max":2,"value":1},{"name":"Glow","min":0,"max":2,"value":1}],"colors":["#f6f9ff","#7fa8ff","#3a5cff"],"palettes":[["#f6f9ff","#7fa8ff","#3a5cff"],["#fff0ff","#c56bff","#7a2bff"],["#fff4e2","#ff6a3c","#d8142e"],["#f0fffb","#4dffd0","#12a7b8"],["#fffbe6","#ffd35a","#ff8a1e"]],"styles":[{"name":"Storm","dials":[1,5,2,1,2,1,1],"colors":["#f6f9ff","#7fa8ff","#3a5cff"]},{"name":"Steady","dials":[1.1,3,1,0.8,0,1,1.3],"colors":["#f6f9ff","#7fa8ff","#3a5cff"]},{"name":"Plasma","dials":[0.6,8,3,1.5,4,0.7,1.5],"colors":["#fff0ff","#c56bff","#7a2bff"]},{"name":"Wrath","dials":[1.9,4,1,0.75,1,1.6,1.3],"colors":["#fff4e2","#ff6a3c","#d8142e"]},{"name":"Static","dials":[0.45,6,3,0.6,5,0.3,0.5],"colors":["#f0fffb","#4dffd0","#12a7b8"]}],"lay":"lanes","fill":3,"dir":90,"perLoop":1}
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
