//{"id":"swirl","name":"Swirl","example":[[[0.64,0.19],[0.8,0.25],[0.93,0.34]]],"reach":1,"dials":[{"name":"Twist","min":0,"max":1,"value":0.5,"in":"Move","main":1},{"name":"Pull inwards","min":0,"max":1,"value":0.7,"in":"Move"},{"name":"Arms","min":2,"max":12,"value":5,"step":1},{"name":"Centre size","min":0,"max":1,"value":0.22},{"name":"Centre darkness","min":0,"max":1,"value":0.85,"main":1},{"name":"Glow","min":0,"max":1,"value":0.5},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1}],"colors":["#d6ecff","#4fa4ff","#4b4dff"],"palettes":[["#d6ecff","#4fa4ff","#4b4dff"],["#ffe3a6","#ff8a2a","#d6263a"],["#f6e6ff","#b46bff","#4a2bd6"],["#e6ffe9","#4dffb0","#0f8f9c"],["#ffffff","#ffb7d8","#ff5f9e"]],"styles":[{"name":"Portal","dials":[0.5,0.7,5,0.22,0.85,0.5,1],"colors":["#d6ecff","#4fa4ff","#4b4dff"]},{"name":"Black hole","dials":[0.8,0.55,2,0.5,1,0.6,1],"colors":["#ffe3a6","#ff8a2a","#d6263a"]},{"name":"Whirlpool","dials":[0.65,0.45,7,0.35,0.6,0.15,1],"colors":["#f2ffff","#9fe8ee","#2f8fa8"]},{"name":"Light tunnel","dials":[0.08,1,12,0.12,0,0.75,1],"colors":["#ffffff","#c79bff","#5a3cff"]}],"moves":1,"nofat":1,"lay":"middle","fill":0,"dir":0}
// What makes a real whirl look real:
// 1 Shape: log spirals; the inside turns faster than the outside, and the rim joins still water with no seam.
// 2 Colour: the scene itself, smeared along the flow; darker down the throat, a thin hot ring round the hole.
// 3 Motion: everything turns AND sinks, faster the deeper it gets; no part of it resets at once.
// 4 Detail: long thin streaks of light ride the stream; a bigger whirl has more and finer ones.
// 5 Tip: the arrow's tip is only the calm rim, so there the effect is exactly nothing.
// Own code. Noise: psrdnoise, Gustavson and McEwan, MIT. An arrow pointing right turns clockwise, left the other way.

float swirl_turn(Path a) { return a.tip.x >= a.root.x ? 1.0 : -1.0; }
float swirl_twist(Path a) { return swirl_turn(a) * mix(0.1, 1.9, a.dial[0]); }
float swirl_sink(Path a) { return mix(0.05, 1.75, a.dial[1]); }

// Where the spot at offset q, share r of the radius, was before sinking for a time s.
vec2 swirl_from(vec2 q, float r, float twist, float s, float sink) {
    float w = (1.0 - r) * (1.0 - r);
    float th = -twist * w * (1.5 + 3.0 * s + 1.1 * w);
    float c = cos(th), d = sin(th);
    return exp(sink * s * w) * vec2(c * q.x - d * q.y, d * q.x + c * q.y);
}

// The calm outer part is a real bend, so neighbouring whirls melt into each other.
vec2 swirl_warp(vec2 p, Path a) {
    vec2 q = p - a.root;
    float r = length(q) / max(a.len, 1e-4);
    if (r >= 1.0) return vec2(0.0);
    return swirl_from(q, r, swirl_twist(a), 0.5, swirl_sink(a)) - q;
}

vec4 swirl_paint(vec2 p, Path a, vec3 pic) {
    vec2 q = p - a.root;
    float r = length(q) / max(a.len, 1e-4);
    if (r >= 0.92) return vec4(0.0);
    r = max(r, 0.004);
    float turn = swirl_turn(a);
    float twist = swirl_twist(a);
    float sink = swirl_sink(a);
    float ang = atan(q.y, q.x);
    float around = turn * ang / TAU;
    float depth = -log(r);
    float big = smoothstep(0.06, 0.7, a.len);
    // The pull surges and eases; the sines are whole waves, so the loop still closes.
    float time = uT * a.dial[6] + 0.045 * sin(TAU * uT + a.seed) + 0.02 * sin(2.0 * TAU * uT + 2.3 * a.seed);

    // Streaks: x stays the same along a stream line, y slides inward by whole tiles.
    float line = around - 0.36 * abs(twist) * depth;
    float slide = mix(1.4, 0.55, a.dial[1]) * depth;
    float wide = floor(4.0 + 6.0 * big), fine = floor(12.0 + 18.0 * big);
    vec2 g;
    float n1 = psrdnoise(vec2(line * wide, slide - 2.0 * time + a.seed), vec2(wide, 2.0), a.seed, g);
    float n2 = psrdnoise(vec2(line * fine + 0.35 * n1, slide * 1.6 - 4.0 * time + a.seed * 1.7), vec2(fine, 4.0), a.seed * 2.0, g);
    float gust = psrdnoise(vec2(line * 2.0, slide * 0.7 - 2.0 * time + a.seed * 2.3), vec2(2.0, 2.0), a.seed * 3.0, g);
    float arm = 0.5 + 0.5 * cos(TAU * a.dial[2] * line + 0.9 * n1 + a.seed);
    arm = arm * arm * (3.0 - 2.0 * arm) * 2.0 - 1.0;
    float streak = (0.68 * arm + 0.22 * n1 + n2 * mix(0.2, 0.42, big)) * (0.8 + 0.5 * gust) + 0.12 * gust;

    // Two copies half a round apart; the reset runs round the whirl as a spiral, never all at once.
    float phase = time - line + a.seed;
    float s0 = fract(phase), s1 = fract(phase + 0.5);
    float w0 = smoothstep(0.2, 0.8, 1.0 - abs(2.0 * s0 - 1.0));
    float w1 = 1.0 - w0;
    // Shifting the four reads by a fixed dither turns repeated edges into fine grain (interleaved gradient noise by Jimenez, from Alan Wolfe, blog.demofox.org, MIT).
    float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    vec3 c0 = vec3(0.0), c1 = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        float o = (float(i) - 2.0 + dither) * 0.02;
        c0 += picture(a.root + swirl_from(q, r, twist, s0 + o, sink));
        c1 += picture(a.root + swirl_from(q, r, twist, s1 + o, sink));
    }
    vec3 col = (c0 * w0 + c1 * w1) * 0.25;

    float inside = smoothstep(1.0, 0.35, r);
    float lit = 1.0 - a.dial[4], dark = 1.0 - lit * lit;

    // Funnel: relief on the streaks and shade down the throat.
    float hole = mix(0.025, 0.3, a.dial[3]) * (1.0 + 0.12 * n1);
    float throat = smoothstep(0.47 + hole, hole, r);
    col *= 1.0 + inside * streak * (streak > 0.0 ? 0.75 : 0.55);
    col *= 1.0 - 0.75 * dark * throat;

    // Light: the scene's own colour, tinted, riding the bright streaks and gathering in a ring.
    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 hue = mix(mix(a.core, a.mid, smoothstep(hole - 0.02, hole + 0.05 + 0.2 * hole, r)), a.edge, smoothstep(hole + 0.1, 0.7, r));
    vec3 tint = mix(hue, hue * (0.4 + 1.2 * min(col / max(luma, 0.08), vec3(1.5))), 0.3);
    float glint = smoothstep(0.2, 0.95, streak) * inside * inside;
    float x = (r - hole) / (0.02 + 0.2 * hole);
    float ring = exp(-x * x * (x < 0.0 ? 5.0 * dark : 1.0));
    float halo = exp(-max(r - hole, 0.0) * 11.0) * inside;
    float side = 0.75 + 0.35 * cos(TAU * (around - time) - 2.0 * depth);
    float shine = 0.6 * glint + 0.32 * halo * (0.8 + 0.6 * streak) + 1.15 * ring * side * (0.8 + 0.5 * streak);
    float well = mix(1.0, smoothstep(0.35, 1.05, r / hole), dark);
    col *= mix(1.0, smoothstep(0.4, 1.3, r / hole), dark);
    shine *= well * 2.4 * a.dial[5];
    float lamp = 1.0 - exp(-1.3 * shine);
    col *= 1.0 - mix(0.8, 0.4, smoothstep(hole, hole + 0.35, r)) * lamp;
    vec3 light = tint * lamp + 0.12 * a.core * smoothstep(0.9, 2.6, shine);
    light += 0.08 * a.edge * smoothstep(1.3, 0.0, r / hole);
    col = 1.0 - (1.0 - clamp(col, 0.0, 1.0)) * (1.0 - clamp(light, 0.0, 1.0));

    float alpha = smoothstep(0.92, 0.5, r);
    return vec4(col * alpha, alpha);
}
