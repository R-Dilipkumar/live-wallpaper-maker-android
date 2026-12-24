package io.github.rdilipkumar.livewallpapermaker.engine.creator

/**
 * GLSL for making frames that were never filmed: find how every part of the picture moves from one frame to the
 * next, then move both frames part of the way and join them. Movement is stored as whole numbers, 1/64 of a texel of
 * the small copies, because every OpenGL ES 3.0 phone can draw into whole-number textures but not into fractions.
 */
internal object MotionShaders {
  private const val HEADER = """#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp isampler2D;
"""

  /** Finds the movement at the moment halfway between the frames, starting from the answer of the coarser level. */
  const val FLOW = HEADER + """in vec2 vUv;
uniform sampler2D uA;      // small copies with mipmaps
uniform sampler2D uB;
uniform isampler2D uPrev;  // flow of the coarser level, in 1/64 texel of level 0
uniform ivec2 uPrevSize;   // 0 = none
uniform vec2 uBase;        // size of level 0 in texels
uniform float uLod;
uniform int uRadius;       // search radius in texels of this level
out ivec4 fragColor;

vec2 prevAt(ivec2 c) { return vec2(texelFetch(uPrev, clamp(c, ivec2(0), uPrevSize - 1), 0).xy) / 64.0; }

float cost(vec2 uv, vec2 v, float px) {
  vec2 h = 0.5 * v / uBase;
  vec2 s = vec2(px) / uBase;
  float sum = 0.0;
  for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
    vec2 o = vec2(float(x), float(y)) * s;
    vec3 d = abs(textureLod(uA, uv - h + o, uLod).rgb - textureLod(uB, uv + h + o, uLod).rgb);
    sum += min(d.r + d.g + d.b, 0.9);
  }
  // Leaving the picture on either side can't be matched.
  vec2 a = uv - h; vec2 b = uv + h;
  float outside = float(a.x < 0.0 || a.y < 0.0 || a.x > 1.0 || a.y > 1.0 || b.x < 0.0 || b.y < 0.0 || b.x > 1.0 || b.y > 1.0);
  return sum / 25.0 + outside * 0.05;
}

void main() {
  float px = exp2(uLod);
  vec2 best = vec2(0.0);
  float bestCost = cost(vUv, best, px);
  vec2 centre = vec2(0.0);
  if (uPrevSize.x > 0) {
    ivec2 c = ivec2(floor(vUv * vec2(uPrevSize)));
    // The coarser level's answer here and around here: borders between things that move differently stay sharp.
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
      vec2 v = prevAt(c + ivec2(x, y));
      if (x == 0 && y == 0) centre = v;
      float k = cost(vUv, v, px);
      if (k < bestCost) { bestCost = k; best = v; }
    }
  }
  vec2 from = best;
  float total = bestCost;
  for (int y = -uRadius; y <= uRadius; y++) for (int x = -uRadius; x <= uRadius; x++) {
    if (x == 0 && y == 0) continue;
    vec2 v = from + vec2(float(x), float(y)) * px;
    float k = cost(vUv, v, px) + 0.03 * length(vec2(float(x), float(y)));
    if (k < total) { total = k; best = v; bestCost = k; }
  }
  // Between texels: the cost falls off in straight lines on both sides of the best match, so where they meet is the
  // real movement.
  for (int round_ = 0; round_ < 2; round_++) {
    float h = px * (round_ == 0 ? 0.5 : 0.25);
    float c0 = cost(vUv, best, px);
    float l = cost(vUv, best - vec2(h, 0.0), px); float r = cost(vUv, best + vec2(h, 0.0), px);
    float d = cost(vUv, best - vec2(0.0, h), px); float u = cost(vUv, best + vec2(0.0, h), px);
    vec2 slope = max(vec2(max(l, r), max(d, u)) - c0, vec2(1e-5));
    vec2 move = clamp(0.5 * vec2(l - r, d - u) / slope, -1.0, 1.0) * h;
    float k = cost(vUv, best + move, px);
    if (k <= c0) { best += move; bestCost = k; } else bestCost = c0;
  }
  fragColor = ivec4(ivec2(clamp(round(best * 64.0), -32000.0, 32000.0)), int(clamp(bestCost, 0.0, 3.0) * 1000.0), 0);
}
"""

  /** Vector median: takes the neighbour's movement that agrees best with all neighbours. Removes lone wrong matches. */
  const val MEDIAN = HEADER + """in vec2 vUv;
uniform isampler2D uFlow;
uniform ivec2 uSize;
out ivec4 fragColor;
void main() {
  ivec2 c = ivec2(floor(vUv * vec2(uSize)));
  ivec4 n[9];
  for (int i = 0; i < 9; i++) n[i] = texelFetch(uFlow, clamp(c + ivec2(i % 3 - 1, i / 3 - 1), ivec2(0), uSize - 1), 0);
  float best = 1e9;
  ivec4 pick = n[4];
  for (int i = 0; i < 9; i++) {
    float s = 0.0;
    for (int j = 0; j < 9; j++) s += distance(vec2(n[i].xy), vec2(n[j].xy)) / (1.0 + float(n[j].z) * 0.02);
    if (s < best) { best = s; pick = n[i]; }
  }
  fragColor = ivec4(pick.xy, n[4].z, 0);
}
"""

  /** How surely each spot stands still between the two frames (titles and logos over a moving picture): 1 = still. */
  const val STILL = HEADER + """in vec2 vUv;
uniform sampler2D uA;
uniform sampler2D uB;
uniform vec2 uPixel;
out vec4 fragColor;
void main() {
  // The spot itself counts most, so thin letters are still seen as still.
  float sum = 0.0;
  for (int i = 0; i < 5; i++) {
    vec2 o = (i == 0 ? vec2(0.0) : vec2(i < 3 ? 1.0 : -1.0, (i & 1) == 0 ? 1.0 : -1.0)) * uPixel * 0.75;
    vec3 d = abs(texture(uA, vUv + o).rgb - texture(uB, vUv + o).rgb);
    sum += max(max(d.r, d.g), d.b) * (i == 0 ? 0.4 : 0.15);
  }
  fragColor = vec4(1.0 - smoothstep(0.025, 0.07, sum));
}
"""

  /** Reads the movement at any spot, smoothly between the map's points. */
  private const val FLOW_AT = """uniform isampler2D uFlow;
uniform ivec2 uSize;
uniform vec2 uBase;
vec2 flowAt(vec2 uv) {
  vec2 p = uv * vec2(uSize) - 0.5;
  ivec2 i = ivec2(floor(p));
  vec2 f = p - vec2(i);
  ivec2 m = uSize - 1;
  vec2 a = vec2(texelFetch(uFlow, clamp(i, ivec2(0), m), 0).xy);
  vec2 b = vec2(texelFetch(uFlow, clamp(i + ivec2(1, 0), ivec2(0), m), 0).xy);
  vec2 c = vec2(texelFetch(uFlow, clamp(i + ivec2(0, 1), ivec2(0), m), 0).xy);
  vec2 d = vec2(texelFetch(uFlow, clamp(i + ivec2(1, 1), ivec2(0), m), 0).xy);
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y) / 64.0 / uBase;
}
vec2 pathAt(vec2 uv, float t) {
  // The flow belongs to the moment halfway; follow the path to where it is at t.
  vec2 v = flowAt(uv);
  return flowAt(uv + (0.5 - t) * v);
}
"""

  /** The picture at uT (0 = first frame, 1 = second). */
  const val BETWEEN = HEADER + FLOW_AT + """in vec2 vUv;
uniform sampler2D uA;
uniform sampler2D uB;
uniform sampler2D uStill;
uniform float uT;
out vec4 fragColor;
// Four by four samples: the usual two by two would blur every new frame a little.
vec3 sharp(sampler2D s, vec2 uv) {
  ivec2 last = textureSize(s, 0) - 1;
  vec2 p = uv * vec2(last + 1) - 0.5;
  ivec2 i = ivec2(floor(p));
  vec2 f = p - vec2(i);
  vec2 w[4];
  w[0] = f * (-0.5 + f * (1.0 - 0.5 * f));
  w[1] = 1.0 + f * f * (-2.5 + 1.5 * f);
  w[2] = f * (0.5 + f * (2.0 - 1.5 * f));
  w[3] = f * f * (-0.5 + 0.5 * f);
  vec3 sum = vec3(0.0);
  for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
    sum += texelFetch(s, clamp(i + ivec2(x - 1, y - 1), ivec2(0), last), 0).rgb * w[x].x * w[y].y;
  }
  return clamp(sum, 0.0, 1.0);
}
void main() {
  vec2 v = pathAt(vUv, uT);
  vec2 fromA = vUv - uT * v;
  vec2 fromB = vUv + (1.0 - uT) * v;
  vec3 a = sharp(uA, fromA);
  vec3 b = sharp(uB, fromB);
  float differ = max(max(abs(a.r - b.r), abs(a.g - b.g)), abs(a.b - b.b));
  float w = mix(uT, smoothstep(0.35, 0.65, uT), smoothstep(0.10, 0.35, differ));
  // Moving parts must not pick up colour from something that stands still, such as a title.
  float far = smoothstep(0.5, 2.0, length(v * uBase));
  float keepA = (1.0 - w) * (1.0 - 0.98 * far * texture(uStill, fromA).r);
  float keepB = w * (1.0 - 0.98 * far * texture(uStill, fromB).r);
  vec3 moved = (a * keepA + b * keepB) / max(keepA + keepB, 1e-4);
  vec3 stay = mix(texture(uA, vUv).rgb, texture(uB, vUv).rgb, uT);
  fragColor = vec4(mix(moved, stay, texture(uStill, vUv).r), 1.0);
}
"""

  /**
   * Mixing two moved frames blurs fine detail, so flowers would pulse between crisp and soft. This gives each spot
   * back as much detail as the real frames have there, and leaves spots that lost nothing alone.
   */
  const val DETAIL = HEADER + FLOW_AT + """in vec2 vUv;
uniform sampler2D uMoved;
uniform sampler2D uA;
uniform sampler2D uB;
uniform float uT;
out vec4 fragColor;
float lightAt(sampler2D s, ivec2 p, ivec2 last) {
  return dot(texelFetch(s, clamp(p, ivec2(0), last), 0).rgb, vec3(0.299, 0.587, 0.114));
}
float detailAt(sampler2D s, vec2 uv) {
  ivec2 last = textureSize(s, 0) - 1;
  ivec2 p = ivec2(floor(uv * vec2(last + 1)));
  float sum = 0.0;
  for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
    ivec2 q = p + ivec2(x, y);
    float here = lightAt(s, q, last);
    sum += abs(here - lightAt(s, q + ivec2(1, 0), last)) + abs(here - lightAt(s, q + ivec2(0, 1), last));
  }
  return sum;
}
void main() {
  vec2 v = pathAt(vUv, uT);
  float wanted = mix(detailAt(uA, vUv - uT * v), detailAt(uB, vUv + (1.0 - uT) * v), uT);
  float missing = clamp((wanted + 0.05) / (detailAt(uMoved, vUv) + 0.05) - 1.0, 0.0, 0.6);
  ivec2 last = textureSize(uMoved, 0) - 1;
  ivec2 p = ivec2(gl_FragCoord.xy);
  vec3 soft = vec3(0.0);
  for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
    soft += texelFetch(uMoved, clamp(p + ivec2(x, y), ivec2(0), last), 0).rgb / 9.0;
  }
  vec3 c = texelFetch(uMoved, p, 0).rgb;
  fragColor = vec4(clamp(c + (c - soft) * missing * 1.5, 0.0, 1.0), 1.0);
}
"""
}
