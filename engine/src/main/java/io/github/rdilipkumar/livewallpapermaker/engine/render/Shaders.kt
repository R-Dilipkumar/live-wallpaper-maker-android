package io.github.rdilipkumar.livewallpapermaker.engine.render

/**
 * GLSL ES 3.0 sources. Quads are -0.5..0.5 with y growing downwards (screen style);
 * vUv follows GL texture convention (v = 1 at the top).
 */
internal object Shaders {

  const val QUAD_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
uniform mat4 uMvp;
out vec2 vUv;
void main() {
  vUv = vec2(aPos.x + 0.5, 0.5 - aPos.y);
  gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
}
"""

  /** Media and text layers: like [QUAD_VS], but can draw past the picture (uUvScale > 1) for mirrored edges. */
  const val LAYER_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
uniform mat4 uMvp;
uniform vec2 uUvScale;
out vec2 vUv;
void main() {
  vec2 p = aPos * uUvScale;
  vUv = vec2(p.x + 0.5, 0.5 - p.y);
  gl_Position = uMvp * vec4(p, 0.0, 1.0);
}
"""

  private const val COMMON = """
float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}
"""

  /** Layer masks (shape cut-outs and edge fades) and the time-of-day colour, shared by layer and gradient shaders. */
  private const val MASK_AND_DAY = """
uniform int uMask;          // 0 none, 1 circle, 2 rounded, 3 heart, 4 star, 5 soft edges, 6 fade top, 7 fade bottom
uniform float uFeather;     // 0..1
uniform vec4 uDay;          // rgb tint, amount
uniform float uDim;

float dot2(vec2 v) { return dot(v, v); }

float sdHeart(vec2 p) {
  p.x = abs(p.x);
  if (p.y + p.x > 1.0) return sqrt(dot2(p - vec2(0.25, 0.75))) - sqrt(2.0) / 4.0;
  return sqrt(min(dot2(p - vec2(0.00, 1.00)), dot2(p - 0.5 * max(p.x + p.y, 0.0)))) * sign(p.x - p.y);
}

float sdStar5(vec2 p, float r, float rf) {
  const vec2 k1 = vec2(0.809016994375, -0.587785252292);
  const vec2 k2 = vec2(-k1.x, k1.y);
  p.x = abs(p.x);
  p -= 2.0 * max(dot(k1, p), 0.0) * k1;
  p -= 2.0 * max(dot(k2, p), 0.0) * k2;
  p.x = abs(p.x);
  p.y -= r;
  vec2 ba = rf * vec2(-k1.y, k1.x) - vec2(0.0, 1.0);
  float h = clamp(dot(p, ba) / dot(ba, ba), 0.0, r);
  return length(p - ba * h) * sign(p.y * ba.x - p.x * ba.y);
}

/** Mask coverage 0..1 at layer position uv (GL convention) for a layer of size px. */
float maskAlpha(vec2 uv, vec2 size) {
  if (uMask == 0) return 1.0;
  vec2 q = vec2(uv.x, 1.0 - uv.y);
  float f = max(uFeather, 0.002);
  float s = min(size.x, size.y);
  vec2 sq = vec2((q.x - 0.5) * size.x / s, (0.5 - q.y) * size.y / s);  // square units, y up
  if (uMask == 1) {
    float d = length(sq) - 0.5;
    return 1.0 - smoothstep(-f * 0.5, 0.0, d);
  }
  if (uMask == 2) {
    vec2 h = 0.5 * size / s;
    float rad = 0.12;
    vec2 d = abs(sq) - (h - rad);
    float dist = length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - rad;
    return 1.0 - smoothstep(-f * 0.25, 0.0, dist);
  }
  if (uMask == 3) {
    float d = sdHeart(sq * 1.25 + vec2(0.0, 0.5));
    return 1.0 - smoothstep(-f * 0.3 - 0.004, 0.0, d);
  }
  if (uMask == 4) {
    float d = sdStar5(sq, 0.48, 0.45);
    return 1.0 - smoothstep(-f * 0.2 - 0.004, 0.0, d);
  }
  if (uMask == 5) {
    float e = min(min(q.x, 1.0 - q.x) * size.x, min(q.y, 1.0 - q.y) * size.y) / s;
    return smoothstep(0.0, f * 0.5 + 0.02, e);
  }
  if (uMask == 6) return smoothstep(0.0, f * 1.5 + 0.05, q.y);
  if (uMask == 7) return smoothstep(0.0, f * 1.5 + 0.05, 1.0 - q.y);
  return 1.0;
}

vec3 applyDay(vec3 rgb) {
  if (uDay.a <= 0.0 && uDim <= 0.0) return rgb;
  vec3 t = uDay.rgb / max(max(uDay.r, uDay.g), max(uDay.b, 0.001));
  return mix(rgb, rgb * t, uDay.a) * (1.0 - uDim);
}
"""

  /** Media/text layers: sampling plus every per-layer effect, in one pass. */
  fun layerFs(oes: Boolean): String {
    val header = if (oes) {
      "#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\nprecision highp float;\nuniform samplerExternalOES uTex;\n"
    } else {
      "#version 300 es\nprecision highp float;\nuniform sampler2D uTex;\n"
    }
    return header + COMMON + MASK_AND_DAY + """
in vec2 vUv;
uniform mat4 uTexMatrix;
uniform float uOpacity;
uniform vec2 uSize;      // drawn size in pixels
uniform float uTime;
uniform vec4 uAdjust;    // brightness, contrast, saturation, hue (radians)
uniform vec4 uTint;      // rgb, amount
uniform float uTemperature; // -1 cool .. 1 warm
uniform vec4 uFx;        // vignette, grain, pixelate cell (px), chromatic offset (px)
uniform vec2 uWave;      // amplitude (px), speed
uniform vec4 uOutline;   // width (px), softness 0..1
uniform vec4 uOutlineColor;
uniform vec4 uShadow;    // offset x, y (px), softness (px), strength
uniform vec4 uShadowColor;
uniform sampler2D uLiveTex;   // painted moving areas: one per channel (r, g, b, a)
uniform int uLiveCount;
uniform vec4 uLive[4];        // kind (1 flow, 2 sway, 3 shimmer, 4 glow, 5 twinkle), angle (rad), speed, amount
uniform vec4 uLiveAnchor[4];  // sway pivot (uv)
out vec4 fragColor;

float pick4(vec4 v, int i) { return i == 0 ? v.x : (i == 1 ? v.y : (i == 2 ? v.z : v.w)); }

const mat3 TO_YIQ = mat3(0.299, 0.596, 0.211, 0.587, -0.274, -0.523, 0.114, -0.322, 0.312);
const mat3 TO_RGB = mat3(1.0, 1.0, 1.0, 0.956, -0.272, -1.106, 0.621, -0.647, 1.703);

vec4 tex(vec2 uv) {
  // Mirrored past the edges (for "keep size" parallax); unchanged inside 0..1.
  vec2 m = 1.0 - abs(1.0 - abs(uv));
  return texture(uTex, (uTexMatrix * vec4(clamp(m, 0.0, 1.0), 0.0, 1.0)).xy);
}

/** How much of the shape is within the outline width around this point (8 directions, 2 rings). */
float outlineAlpha(vec2 uv) {
  vec2 r = vec2(uOutline.x) / uSize;
  float hard = 0.0;
  float soft = 0.0;
  for (int i = 0; i < 8; i++) {
    float ang = float(i) * 0.7853982 + 0.3926991;
    vec2 d = vec2(cos(ang), sin(ang));
    float near = tex(uv + d * r * 0.5).a;
    float far = tex(uv + d * r).a;
    hard = max(hard, max(near, far));
    soft += near * 0.09 + far * 0.035;
  }
  return mix(hard, min(1.0, soft * 1.6), uOutline.y);
}

/** The shape's alpha, moved by the shadow offset and softened. */
float shadowAlpha(vec2 uv) {
  vec2 o = uv - uShadow.xy / uSize;
  vec2 s = vec2(uShadow.z) / uSize;
  return (tex(o).a * 0.36 + tex(o + vec2(s.x, 0.0)).a * 0.16 + tex(o - vec2(s.x, 0.0)).a * 0.16
    + tex(o + vec2(0.0, s.y)).a * 0.16 + tex(o - vec2(0.0, s.y)).a * 0.16);
}

void main() {
  vec2 uv = vUv;
  if (uFx.z > 1.0) {
    vec2 cell = vec2(uFx.z) / uSize;
    uv = (floor(uv / cell) + 0.5) * cell;
  }
  if (uWave.x > 0.0) {
    float t = uTime * uWave.y;
    uv.x += sin(uv.y * 16.0 + t * 2.1) * uWave.x / uSize.x;
    uv.y += cos(uv.x * 12.0 + t * 1.7) * uWave.x * 0.6 / uSize.y;
  }
  // Painted moving areas bend where the picture is read (sway, shimmer) or blend in moving copies (flow).
  vec4 liveMask = vec4(0.0);
  vec2 liveOff = vec2(0.0);
  float glow = 0.0;
  float twinkle = 0.0;
  if (uLiveCount > 0) {
    liveMask = texture(uLiveTex, vec2(clamp(uv.x, 0.0, 1.0), 1.0 - clamp(uv.y, 0.0, 1.0)));
    for (int i = 0; i < 4; i++) {
      if (i >= uLiveCount) break;
      float m = pick4(liveMask, i);
      if (m < 0.003) continue;
      vec4 p = uLive[i];
      int kind = int(p.x + 0.5);
      float t = uTime * p.z;
      if (kind == 2) {
        float a = p.w * 0.09 * sin(t * 2.2);
        vec2 d = (uv - uLiveAnchor[i].xy) * uSize;
        vec2 r = vec2(d.x * cos(a) - d.y * sin(a), d.x * sin(a) + d.y * cos(a));
        liveOff += (r - d) / uSize * m;
      } else if (kind == 3) {
        vec2 q = uv * uSize / 38.0;
        liveOff += vec2(sin(q.y * 1.7 + t * 5.0), cos(q.x * 1.3 + t * 4.3)) * (p.w * 7.0 / uSize) * m;
      } else if (kind == 4) {
        glow += m * p.w * (0.5 + 0.5 * sin(t * 2.6));
      }
    }
    uv += liveOff;
  }
  vec4 c;
  if (uFx.w > 0.0) {
    vec2 o = vec2(uFx.w / uSize.x, 0.0);
    vec4 r = tex(uv + o);
    vec4 g = tex(uv);
    vec4 b = tex(uv - o);
    c = vec4(r.r, g.g, b.b, max(g.a, max(r.a, b.a)));
  } else {
    c = tex(uv);
  }
  if (uLiveCount > 0) {
    for (int i = 0; i < 4; i++) {
      if (i >= uLiveCount) break;
      float m = pick4(liveMask, i);
      vec4 p = uLive[i];
      if (m < 0.003 || int(p.x + 0.5) != 1) continue;
      // Flow: two copies sliding along the direction, cross-faded so the loop has no jump.
      vec2 dir = vec2(cos(p.y), -sin(p.y)) * (12.0 + 70.0 * p.w) / uSize;
      float ph1 = fract(uTime * p.z * 0.35);
      float ph2 = fract(uTime * p.z * 0.35 + 0.5);
      float w1 = 1.0 - abs(1.0 - 2.0 * ph1);
      vec4 fc = tex(uv - dir * ph1) * w1 + tex(uv - dir * ph2) * (1.0 - w1);
      c = mix(c, fc, m);
    }
    for (int i = 0; i < 4; i++) {
      if (i >= uLiveCount) break;
      float m = pick4(liveMask, i);
      vec4 p = uLive[i];
      if (m < 0.003 || int(p.x + 0.5) != 5) continue;
      // Twinkle: bright spots flicker, each at its own pace.
      float n = hash12(floor(uv * uSize / 5.0));
      float lum = dot(c.rgb, vec3(0.299, 0.587, 0.114)) / max(c.a, 0.001);
      float tw = pow(0.5 + 0.5 * sin(uTime * p.z * (1.5 + 4.0 * n) + n * 40.0), 6.0);
      twinkle += m * p.w * tw * smoothstep(0.35, 0.8, lum);
    }
  }
  float a = c.a;
  // Outline and shadow look at the shape around this point, so they also draw where the picture is see-through.
  float ol = uOutline.x > 0.0 ? outlineAlpha(uv) : 0.0;
  float sh = uShadow.w > 0.0 ? shadowAlpha(uv) * uShadow.w : 0.0;
  if (a < 0.002 && ol < 0.002 && sh < 0.002) discard;
  vec3 rgb = a > 0.002 ? c.rgb / a : vec3(0.0);

  rgb += uAdjust.x;
  rgb = (rgb - 0.5) * uAdjust.y + 0.5;
  if (uTemperature != 0.0) {
    // Warmer light has more red and less blue; the brightness stays the same.
    vec3 warm = rgb * vec3(1.0 + 0.32 * uTemperature, 1.0 + 0.04 * uTemperature, 1.0 - 0.38 * uTemperature);
    rgb = warm * (dot(max(rgb, 0.0), vec3(0.299, 0.587, 0.114)) + 0.001) / (dot(max(warm, 0.0), vec3(0.299, 0.587, 0.114)) + 0.001);
  }
  float l = dot(rgb, vec3(0.299, 0.587, 0.114));
  rgb = mix(vec3(l), rgb, uAdjust.z);
  if (uAdjust.w != 0.0) {
    vec3 yiq = TO_YIQ * rgb;
    float cs = cos(uAdjust.w);
    float sn = sin(uAdjust.w);
    yiq.yz = vec2(yiq.y * cs - yiq.z * sn, yiq.y * sn + yiq.z * cs);
    rgb = TO_RGB * yiq;
  }
  if (uTint.a > 0.0) {
    float tl = dot(rgb, vec3(0.299, 0.587, 0.114));
    rgb = mix(rgb, uTint.rgb * (tl * 1.3 + 0.08), uTint.a);
  }
  if (uFx.x > 0.0) {
    float d = distance(vUv, vec2(0.5)) * 1.4142;
    rgb *= 1.0 - uFx.x * smoothstep(0.3, 1.0, d);
  }
  if (uFx.y > 0.0) {
    rgb += (hash12(vUv * uSize + fract(floor(uTime * 12.0) * 0.618034) * 517.0) - 0.5) * uFx.y * 0.35;
  }
  rgb = rgb * (1.0 + glow * 0.7) + twinkle * 0.9;
  rgb = clamp(applyDay(rgb), 0.0, 1.0);
  vec4 col = vec4(rgb * a, a);
  if (ol > 0.0 || sh > 0.0) {
    vec4 under = vec4(uShadowColor.rgb, 1.0) * sh;
    vec4 line = vec4(applyDay(uOutlineColor.rgb), 1.0) * ol * uOutlineColor.a;
    under = line + under * (1.0 - line.a);
    col += under * (1.0 - a);
  }
  col *= uOpacity * maskAlpha(vUv, uSize);
  if (col.a < 0.002) discard;
  fragColor = col;
}
"""
  }

  val GRADIENT_FS = """#version 300 es
precision highp float;
""" + COMMON + MASK_AND_DAY + """
in vec2 vUv;
uniform vec4 uColors[4];
uniform int uCount;
uniform vec2 uDir;       // unit direction in pixels (y down)
uniform int uRadial;
uniform float uPhase;    // 0..1, flowing colours
uniform int uFlow;
uniform float uOpacity;
uniform vec2 uSize;
out vec4 fragColor;

vec4 ramp(float t) {
  float x = clamp(t, 0.0, 1.0) * float(uCount - 1);
  int i = min(int(floor(x)), uCount - 2);
  float f = x - float(i);
  f = f * f * (3.0 - 2.0 * f);
  return mix(uColors[i], uColors[i + 1], f);
}

void main() {
  vec2 q = vec2(vUv.x, 1.0 - vUv.y);
  vec2 p = (q - 0.5) * uSize;
  float t;
  if (uRadial == 1) {
    t = length(p) / (0.5 * length(uSize));
  } else {
    float span = abs(uDir.x) * uSize.x + abs(uDir.y) * uSize.y;
    t = dot(p, uDir) / span + 0.5;
  }
  if (uFlow == 1) {
    float x = fract(t * 0.5 + uPhase);
    t = 1.0 - abs(2.0 * x - 1.0);
  }
  vec4 c = ramp(t);
  vec3 rgb = applyDay(c.rgb) + (hash12(gl_FragCoord.xy) - 0.5) / 255.0;
  float a = c.a * uOpacity * maskAlpha(vUv, uSize);
  fragColor = vec4(rgb * a, a);
}
"""

  /** Water ripples from taps: bends the finished scene around expanding rings. */
  val RIPPLE_FS = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uScene;
uniform vec4 uRipples[6];   // centre (uv), age 0..1, strength
uniform int uCount;
uniform vec2 uSize;
out vec4 fragColor;
void main() {
  vec2 asp = vec2(uSize.x / uSize.y, 1.0);
  vec2 offset = vec2(0.0);
  float light = 0.0;
  for (int i = 0; i < 6; i++) {
    if (i >= uCount) break;
    vec4 r = uRipples[i];
    vec2 d = (vUv - r.xy) * asp;
    float dist = length(d);
    float radius = r.z * 0.75;
    float x = dist - radius;
    float fade = (1.0 - r.z) * (1.0 - r.z) * r.w;
    float wave = sin(x * 70.0) * exp(-x * x * 160.0) * fade;
    vec2 dir = dist > 0.0001 ? d / dist : vec2(0.0);
    offset += dir / asp * wave * 0.024;
    light += wave * 0.16;
  }
  vec4 c = texture(uScene, vUv + offset);
  fragColor = vec4(c.rgb + light, 1.0);
}
"""

  /** Sparks flying out of a tap (points built from gl_VertexID). */
  const val BURST_VS = """#version 300 es
uniform mat4 uMvp;
uniform vec2 uOrigin;   // pixels
uniform float uAge;     // seconds
uniform float uScale;   // pixel scale for this screen
out float vAlpha;
out float vSeed;
float h(float n) { return fract(sin(n * 91.3458 + 17.17) * 47453.5453); }
void main() {
  float id = float(gl_VertexID);
  float a = h(id) * 6.2831853;
  float sp = (180.0 + 520.0 * h(id + 3.1)) * uScale;
  float t = uAge;
  vec2 dir = vec2(cos(a), sin(a));
  vec2 p = uOrigin + dir * sp * t * (1.0 - 0.45 * t) + vec2(0.0, 260.0 * uScale) * t * t;
  float life = 0.7 + 0.6 * h(id + 7.7);
  float k = clamp(t / life, 0.0, 1.0);
  vAlpha = pow(1.0 - k, 1.6) * (0.6 + 0.4 * sin(t * 30.0 + id));
  vSeed = h(id + 9.9);
  gl_Position = uMvp * vec4(p, 0.0, 1.0);
  gl_PointSize = (6.0 + 10.0 * h(id + 5.5)) * uScale * (1.0 - 0.5 * k);
}
"""

  const val BURST_FS = """#version 300 es
precision mediump float;
in float vAlpha;
in float vSeed;
uniform vec4 uColor;
out vec4 fragColor;
void main() {
  vec2 pc = gl_PointCoord - 0.5;
  float d = length(pc);
  float star = max(smoothstep(0.08, 0.0, abs(pc.x)) * smoothstep(0.5, 0.0, abs(pc.y)),
                   smoothstep(0.08, 0.0, abs(pc.y)) * smoothstep(0.5, 0.0, abs(pc.x)));
  float a = (smoothstep(0.5, 0.0, d) * 0.7 + star * 0.6) * vAlpha * uColor.a;
  vec3 rgb = mix(uColor.rgb, vec3(1.0), 0.35 * vSeed);
  fragColor = vec4(rgb * a, a);
}
"""

  /** A soft light that blooms where you tap. */
  const val GLOW_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform vec4 uColor;
uniform float uFade;
out vec4 fragColor;
void main() {
  float d = length(vUv - 0.5) * 2.0;
  float a = min(1.0, exp(-d * d * 4.0) + 0.7 * exp(-d * d * 40.0)) * (1.0 - smoothstep(0.85, 1.0, d)) * uFade * uColor.a;
  fragColor = vec4(uColor.rgb * a, a);
}
"""

  const val PARTICLE_VS = """#version 300 es
uniform mat4 uMvp;
uniform float uTime;
uniform int uKind;
uniform float uSizeScale;
uniform float uWind;
out float vAlpha;
out float vSeed;
out vec2 vDir;
out float vSpin;

float h(float n) { return fract(sin(n * 127.1 + 311.7) * 43758.5453); }

void main() {
  float id = float(gl_VertexID);
  float r1 = h(id + 0.13);
  float r2 = h(id + 1.71);
  float r3 = h(id + 2.93);
  float r4 = h(id + 4.17);
  float t = uTime;
  vec2 p;
  float size;
  float alpha;
  if (uKind == 0) {            // snow
    p.y = fract(r2 + t * (0.035 + 0.06 * r3));
    p.x = fract(r1 + uWind * t * 0.04 + 0.015 * sin(t * (0.6 + r4) + r1 * 6.283));
    size = 7.0 + 15.0 * r3 * r3;
    alpha = 0.55 + 0.45 * r4;
  } else if (uKind == 1) {     // rain
    p.y = fract(r2 + t * (0.7 + 0.6 * r3));
    p.x = fract(r1 + uWind * p.y * 0.12);
    size = 22.0 + 26.0 * r3;
    alpha = 0.22 + 0.33 * r4;
  } else if (uKind == 2) {     // bokeh
    p.y = fract(r2 - t * (0.006 + 0.012 * r3));
    p.x = fract(r1 + 0.02 * sin(t * 0.25 + r4 * 6.283) + uWind * t * 0.01);
    size = 50.0 + 150.0 * r3;
    alpha = 0.10 + 0.22 * r4;
  } else if (uKind == 3) {     // stars
    p = vec2(r1, r2);
    size = 2.0 + 4.0 * r3 * r3;
    alpha = 0.35 + 0.65 * (0.5 + 0.5 * sin(t * (0.8 + 2.5 * r4) + r1 * 40.0));
  } else if (uKind == 4) {     // fireflies
    p = fract(vec2(
      r1 + 0.06 * sin(t * (0.15 + 0.2 * r3) + r4 * 6.283),
      r2 + 0.06 * cos(t * (0.12 + 0.2 * r4) + r3 * 6.283)));
    size = 10.0 + 14.0 * r3;
    alpha = pow(0.5 + 0.5 * sin(t * (0.7 + 1.3 * r4) + r1 * 20.0), 3.0);
  } else if (uKind == 6) {     // shooting stars: wait, then a quick streak
    float period = 3.5 + 8.0 * r3;
    float ph = fract(t / period + r4);
    float k = ph / 0.1;
    vec2 dir = normalize(vec2(-0.8 + uWind * 0.9, 0.6));
    p = vec2(r1 * 1.1 + 0.05, r2 * 0.55 - 0.05) + dir * k * 0.5;
    size = 110.0 + 90.0 * r3;
    alpha = ph < 0.1 ? sin(k * 3.14159) : 0.0;
    vDir = dir;
  } else if (uKind == 7) {     // embers: glowing sparks rising and flickering
    p.y = 1.0 - fract(r2 + t * (0.05 + 0.09 * r3));
    p.x = fract(r1 + 0.03 * sin(t * (1.5 + 2.0 * r4) + r1 * 20.0) + uWind * t * 0.01);
    size = 4.0 + 8.0 * r3;
    alpha = (0.55 + 0.45 * sin(t * (6.0 + 6.0 * r4) + r1 * 30.0)) * smoothstep(0.0, 0.35, p.y);
  } else if (uKind == 8) {     // petals: drifting down and turning
    p.y = fract(r2 + t * (0.03 + 0.04 * r3));
    p.x = fract(r1 + 0.06 * sin(t * (0.8 + r4) + r1 * 6.283) + uWind * t * 0.03);
    size = 16.0 + 20.0 * r3;
    alpha = 0.9 * smoothstep(0.0, 0.04, p.y) * smoothstep(1.0, 0.96, p.y);
    vSpin = t * (0.8 + 2.0 * r4) + r1 * 6.283;
  } else {                     // bubbles
    p.y = fract(r2 - t * (0.025 + 0.045 * r3));
    p.x = fract(r1 + 0.02 * sin(t * (0.7 + r4) + r1 * 6.283) + uWind * t * 0.01);
    size = 14.0 + 40.0 * r3;
    alpha = 0.55 + 0.3 * r4;
  }
  if (uKind == 0 || uKind == 1 || uKind == 2 || uKind == 5) {
    alpha *= smoothstep(0.0, 0.04, p.y) * smoothstep(1.0, 0.96, p.y);
  }
  vAlpha = alpha;
  vSeed = r4;
  if (uKind != 6) vDir = vec2(1.0, 0.0);
  if (uKind != 8) vSpin = 0.0;
  gl_Position = uMvp * vec4(p - 0.5, 0.0, 1.0);
  gl_PointSize = max(1.0, size * uSizeScale);
}
"""

  // Uniforms shared with the vertex shader must use its precision (highp), or strict drivers (Mali) refuse to link.
  const val PARTICLE_FS = """#version 300 es
precision mediump float;
in float vAlpha;
in float vSeed;
in vec2 vDir;
in float vSpin;
uniform highp int uKind;
uniform vec4 uColor;
uniform float uOpacity;
uniform highp float uWind;
out vec4 fragColor;
void main() {
  vec2 pc = gl_PointCoord - 0.5;
  float d = length(pc);
  float a;
  if (uKind == 1) {
    float x = pc.x + pc.y * uWind * 0.35;
    a = smoothstep(0.05, 0.0, abs(x)) * smoothstep(0.5, 0.15, abs(pc.y));
  } else if (uKind == 2) {
    a = smoothstep(0.5, 0.38, d) * (0.75 + 0.25 * smoothstep(0.3, 0.46, d));
  } else if (uKind == 4) {
    a = exp(-d * d * 28.0);
  } else if (uKind == 5) {
    a = smoothstep(0.5, 0.44, d) * (0.18 + 0.82 * smoothstep(0.3, 0.44, d));
  } else if (uKind == 3) {
    a = smoothstep(0.5, 0.0, d);
    a = a * a;
  } else if (uKind == 6) {
    // A thin streak along the direction, brightest at the front.
    float along = dot(pc, vDir);
    float across = abs(pc.x * vDir.y - pc.y * vDir.x);
    float head = smoothstep(-0.5, 0.45, along);
    a = smoothstep(0.03, 0.0, across) * head * head * smoothstep(0.5, 0.42, abs(along));
  } else if (uKind == 7) {
    a = exp(-d * d * 30.0);
  } else if (uKind == 8) {
    vec2 q = vec2(pc.x * cos(vSpin) - pc.y * sin(vSpin), pc.x * sin(vSpin) + pc.y * cos(vSpin));
    a = smoothstep(0.43, 0.36, length(q * vec2(1.0, 2.1)));
  } else {
    a = smoothstep(0.5, 0.1, d);
  }
  a *= vAlpha * uColor.a * uOpacity;
  vec3 rgb = uColor.rgb;
  if (uKind == 2) rgb = mix(rgb, vec3(1.0, 0.85 + 0.15 * vSeed, 0.7 + 0.3 * vSeed), 0.35);
  fragColor = vec4(rgb * a, a);
}
"""

  /** 9-tap Gaussian done with 5 bilinear fetches; run horizontally then vertically. */
  const val BLUR_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uStep;
out vec4 fragColor;
void main() {
  vec4 c = texture(uTex, vUv) * 0.2270270270;
  c += texture(uTex, vUv + uStep * 1.3846153846) * 0.3162162162;
  c += texture(uTex, vUv - uStep * 1.3846153846) * 0.3162162162;
  c += texture(uTex, vUv + uStep * 3.2307692308) * 0.0702702703;
  c += texture(uTex, vUv - uStep * 3.2307692308) * 0.0702702703;
  fragColor = c;
}
"""

  /** 2D scene transitions. 3D flips/cubes are drawn with tilted quads instead. */
  val TRANSITION_FS = """#version 300 es
precision highp float;
""" + COMMON + """
in vec2 vUv;
uniform sampler2D uFrom;
uniform sampler2D uTo;
uniform float uP;
uniform int uType;
uniform vec2 uDir;
uniform vec4 uColor;
uniform vec2 uSize;
out vec4 fragColor;

bool inside(vec2 uv) { return uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0; }
vec4 from(vec2 uv) { return inside(uv) ? texture(uFrom, uv) : vec4(0.0, 0.0, 0.0, 1.0); }
vec4 to(vec2 uv) { return inside(uv) ? texture(uTo, uv) : vec4(0.0, 0.0, 0.0, 1.0); }

float noise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash12(i);
  float b = hash12(i + vec2(1.0, 0.0));
  float c = hash12(i + vec2(0.0, 1.0));
  float d = hash12(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
  vec2 uv = vUv;
  float p = uP;
  vec2 c = vec2(0.5);
  if (uType == 2) {          // fade through colour
    fragColor = p < 0.5 ? mix(from(uv), uColor, p * 2.0) : mix(uColor, to(uv), (p - 0.5) * 2.0);
  } else if (uType == 3) {   // slide in over the old scene
    vec2 tuv = uv + uDir * (1.0 - p);
    fragColor = inside(tuv) ? to(tuv) : from(uv);
  } else if (uType == 4) {   // push the old scene out
    vec2 fuv = uv - uDir * p;
    vec2 tuv = uv - uDir * (p - 1.0);
    fragColor = inside(tuv) ? to(tuv) : from(fuv);
  } else if (uType == 5) {   // zoom in
    vec4 a = from(c + (uv - c) / (1.0 + p * 0.8));
    vec4 b = to(c + (uv - c) / (1.25 - 0.25 * p));
    fragColor = mix(a, b, smoothstep(0.15, 0.85, p));
  } else if (uType == 6) {   // zoom out
    vec4 a = from(c + (uv - c) / (1.0 - p * 0.35));
    vec4 b = to(c + (uv - c) / (0.8 + 0.2 * p));
    fragColor = mix(a, b, smoothstep(0.15, 0.85, p));
  } else if (uType == 9) {   // circle reveal
    vec2 asp = vec2(uSize.x / uSize.y, 1.0);
    float d = length((uv - c) * asp);
    float r = p * length(asp) * 0.55;
    fragColor = mix(to(uv), from(uv), smoothstep(r - 0.015, r + 0.015, d));
  } else if (uType == 10) {  // wipe
    float along = dot(uv - c, uDir) + 0.5;
    float e = 0.08;
    float m = 1.0 - smoothstep(p * (1.0 + e) - e, p * (1.0 + e), along);
    fragColor = mix(from(uv), to(uv), m);
  } else if (uType == 11) {  // noise dissolve
    float n = noise(uv * uSize / 28.0) * 0.7 + noise(uv * uSize / 7.0) * 0.3;
    float m = smoothstep(n - 0.06, n + 0.06, p * 1.12 - 0.06);
    fragColor = mix(from(uv), to(uv), m);
  } else if (uType == 12) {  // blur through
    vec4 a = textureLod(uFrom, uv, p * 7.0);
    vec4 b = textureLod(uTo, uv, (1.0 - p) * 7.0);
    fragColor = mix(a, b, smoothstep(0.3, 0.7, p));
  } else {                   // crossfade
    fragColor = mix(from(uv), to(uv), p);
  }
}
"""
}
