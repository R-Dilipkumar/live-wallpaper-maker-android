//{"id":"aura","name":"Aura","example":[[[0.5,0.84],[0.49,0.62],[0.5,0.4]]],"dials":[{"name":"Aura size","min":0,"max":1,"value":0.5},{"name":"Wisps","min":0,"max":1,"value":0.55,"main":1},{"name":"Brightness","min":0,"max":1,"value":0.55,"main":1},{"name":"Distance from body","min":0,"max":1,"value":0},{"name":"Softness","min":0,"max":1,"value":0.45},{"name":"Pulse","min":0,"max":1,"value":0.25,"in":"Move"},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1}],"colors":["#e2f3ff","#4aa8ff","#1a4fe0"],"palettes":[["#e2f3ff","#4aa8ff","#1a4fe0"],["#fff6d0","#ffb52e","#e0480c"],["#f6e4ff","#a65bff","#5a1be0"],["#eaffe6","#3dffa0","#0a9a78"],["#ffe9ee","#ff4f7a","#a80f3c"]],"styles":[{"name":"Calm spirit","dials":[0.55,0.2,0.4,0.1,0.8,0.4,1],"colors":["#eaffe6","#3dffa0","#0a9a78"]},{"name":"Power-up","dials":[0.85,0.85,0.8,0,0.42,0.5,3],"colors":["#fff6d0","#ffb52e","#e0480c"]},{"name":"Force field","dials":[0.3,0.1,0.55,0.75,0.12,0.6,1],"colors":["#e2f3ff","#4ad4ff","#1a4fe0"]},{"name":"Dark magic","dials":[0.7,1,0.55,0.3,0.5,0.2,2],"colors":["#f6e4ff","#a65bff","#5a1be0"]}],"reach":1.6,"nofat":1,"lay":"outline","fill":0,"dir":-90}
// What makes it look real:
// 1 Shape: a shell that hugs the outline, tight on the windward side, drawn out into long tongues the way the arrow points.
// 2 Colour: a hair-thin near-white line on the outline, then the pure tint, then a deep saturated tint fading into air.
// 3 Motion: long streaks race along the arrow, big tongues surge slowly, both at different pace so nothing pulses evenly.
// 4 Tip: tongues thin out and break into filaments, they never stop at an edge.
// 5 Belonging: its light falls on the scene (textures near it brighten in its colour) and as a rim on the subject.
// Own code. Noise: psrdnoise (MIT, Gustavson and McEwan).

float aura_reachMask(vec2 p, Path a){
  float q = a.along < 0.0 ? length(p-a.root) : (a.along > a.len ? length(p-a.tip) : abs(a.across));
  return 1.0 - smoothstep(mix(0.36, 0.60, a.dial[0]), mix(0.90, 1.45, a.dial[0]), q/(a.len+1e-4));
}
// 0 = straight, 1 = bent back on itself
float aura_bent(Path a){ return 1.0 - smoothstep(0.45, 0.95, length(a.tip-a.root)/(a.len+1e-4)); }
// a strongly bent arrow gets a slimmer body, so the inside of the bend stays open
float aura_girth(Path a){
  return a.width*mix(0.68, 1.32, a.dial[0])*mix(1.0, 0.38, aura_bent(a));
}
// egg around the arrow, in the arrow's own bent space, for pictures with no subject
float aura_drop(vec2 q, Path a){
  float y = clamp(q.y, 0.16*a.len, 0.74*a.len);
  float r = aura_girth(a)*1.15*(1.0 - 0.62*smoothstep(0.16, 0.86, y/a.len));
  return length(vec2(q.x, q.y-y)) - r;
}
// 0 = the arrow starts on the subject, 1 = no subject near it
float aura_free(Path a){
  return smoothstep(0.26, 0.55, subject(mix(a.root, a.tip, 0.25))/(a.len+1e-4));
}
// position around the egg: x runs along its skin, y is how far up the arrow the skin faces, -1..1
vec2 aura_skin(Path a){
  float y = clamp(a.along, 0.16*a.len, 0.74*a.len);
  float ang = atan(a.along-y, abs(a.across) + 1e-4);
  return vec2(y + aura_girth(a)*ang, sin(ang));
}
float aura_dist(vec2 p, Path a, float side, float back, float free){
  float s = free < 1.0 ? subject(p - a.dir*back + vec2(-a.dir.y, a.dir.x)*side) : 0.0;
  float b = free > 0.0 ? aura_drop(vec2(a.across+side, a.along-back), a) : 0.0;
  return mix(s, b, free);
}
float aura_cell(Path a){ return 0.125*pow(a.len, 0.72); }
float aura_size(Path a){ return exp2(2.0*a.dial[0] - 1.0); }
float aura_gap(Path a){ return a.dial[3]*0.085*a.len; }
// two unequal beats a round, like a heart, so it never blinks evenly
float aura_beat(float x){
  float one = 0.5 + 0.5*cos(TAU*x), two = 0.5 + 0.5*cos(TAU*(x - 0.27));
  return one*one*one*one + 0.55*two*two*two*two*two*two;
}

vec2 aura_warp(vec2 p, Path a){
  float mask = aura_reachMask(p, a);
  if(mask <= 0.0) return vec2(0.0);
  float s = subject(p), d = min(s, aura_drop(vec2(a.across, a.along), a));
  float air = smoothstep(0.0, 0.03*a.len, s) * exp(-max(d, 0.0)/(0.12*a.len*aura_size(a)));
  if(air*mask < 0.002) return vec2(0.0);
  float c = aura_cell(a)*0.55; vec2 g;
  psrdnoise(vec2(a.across/c + a.seed*3.1, a.along/(1.8*c) - 8.0*a.dial[6]*uT), vec2(0.0, 8.0), TAU*uT, g);
  return (vec2(-a.dir.y, a.dir.x)*g.x + a.dir*g.y*0.4) * 0.0028*a.len*(0.4 + 0.8*a.dial[1])*air*mask;
}

vec4 aura_paint(vec2 p, Path a, vec3 pic){
  float mask = aura_reachMask(p, a);
  if(mask <= 0.0) return vec4(0.0);
  float len = a.len, size = aura_size(a), wisp = a.dial[1], soft = a.dial[4], free = aura_free(a);
  float gap = aura_gap(a), away = smoothstep(0.0, 0.25, a.dial[3]);
  float body0 = aura_dist(p, a, 0.0, 0.0, free), d0 = body0 - gap;
  float bent = aura_bent(a), reach = 0.34*len*size*(1.0 - 0.35*bent), c = aura_cell(a);
  float haloW = 0.15*len*sqrt(size)*mix(0.5, 1.7, soft), far = reach*1.6 + 2.5*haloW;
  if(d0 > far) return vec4(0.0);
  mask *= 1.0 - smoothstep(0.55, 1.0, d0/far);

  float go = a.dial[6]*uT;
  float beat = a.dial[5]*(1.25*aura_beat(go - 0.35*max(d0, 0.0)/len + 0.13*a.seed) - 0.50);
  float amt = mix(0.52, 1.50, a.dial[2])*(1.0 + beat);
  float surge = 0.05*sin(TAU*uT + a.seed) + 0.03*sin(TAU*2.0*uT + a.seed*2.3);
  vec2 g1, g2, g3;
  float big = psrdnoise(vec2(a.across/(1.5*c) + a.seed, a.along/(4.2*c) - 2.0*go - surge), vec2(0.0, 2.0), TAU*uT, g1);
  // on a subject the streaks run along the arrow; round an egg they are short rays that leave the skin and bend its way
  vec2 skin = aura_skin(a);
  float ray = skin.x - 1.5*max(body0, 0.0)*(1.0 - skin.y*skin.y) + 0.5*c*big;
  vec2 flowA = mix(vec2(a.across/(0.62*c) + big*0.35, a.along/(2.9*c)), vec2(ray/(0.80*c), body0/(2.4*c)), free);
  float mid = psrdnoise(vec2(flowA.x + a.seed*1.7, flowA.y - 4.0*go), vec2(0.0, 4.0), TAU*uT, g2);
  vec2 flowB = mix(vec2(a.across/(0.26*c), a.along/(1.9*c)), vec2(ray/(0.30*c), body0/(1.7*c)), free);
  float fine = psrdnoise(vec2(flowB.x + a.seed*2.9 + mid*0.5, flowB.y - 8.0*go), vec2(0.0, 8.0), TAU*uT, g3);
  float girth = aura_girth(a);
  float big01 = smoothstep(0.08, 0.40, len);
  float wob = (0.20*big + 0.05*mid)*girth*free*mix(0.35, 1.25, wisp)*(1.0 - 0.35*soft*soft);
  d0 += wob;
  float m = clamp(0.5 + 0.38*big + 0.27*mid, 0.0, 1.0);
  float tongue = reach*mix(0.50 + 0.10*m, 0.05 + 1.40*m*m, wisp)*(1.0 + 0.45*beat);

  float r0 = 0.040*len*sqrt(size)*mix(1.0, 0.55 + 0.9*m, min(1.0, 0.3 + wisp))*mix(1.0, mix(2.1, 1.45, big01), free)*0.45*exp2(2.6*soft);
  // with no subject the skin itself throws the light: short all round, longest where the arrow points
  float lee = 0.5 + 0.5*skin.y;
  r0 *= mix(1.0, mix(0.80, 3.0, lee*lee)*mix(1.0, 0.45 + 1.6*m*m, wisp), free);
  float heat = exp(-max(d0, 0.0)/r0);
  float side = (0.55*big + 0.3*mid)*0.10*wisp*len;
  for(int i = 1; i <= 4; i++){
    float f = float(i)*0.25, lift = reach*1.15*f;
    float d = aura_dist(p, a, side*f, lift, free) - gap + wob;
    float h = exp(-max(d, 0.0)/(r0*(1.0 + 0.3*f)));
    heat = 1.0 - (1.0-heat)*(1.0 - h*0.62*(1.0 - 0.75*free)*(1.0 - smoothstep(0.25, 1.1, lift/tongue)));
  }
  float blur = smoothstep(0.45, 1.0, soft);
  float streak = clamp(0.5 + 0.30*mid*(1.0 - 0.45*blur) + 0.34*fine*(1.0 - 0.9*blur), 0.0, 1.0);
  float torn = mix(0.72, 0.08 + 1.25*streak*streak, clamp(wisp*1.15, 0.0, 1.0));
  float body = heat*mix(torn, 1.0, heat*heat*mix(0.50, 0.38, wisp)*(1.0 - 0.45*free));

  float open = 1.0 - bent;
  mask *= 1.0 - bent*smoothstep(0.0, 0.22, a.t - 1.0);
  mask *= mix(1.0, 1.0 - smoothstep(mix(0.8, 1.7, open)*girth + gap, mix(1.5, 3.4, open)*girth + gap, abs(a.across)), free);
  // pushed away from the body, the shell keeps a clear band of air on its inner side
  float air = mix(1.0, smoothstep(-1.0, 0.15, d0/(gap + 1e-4)), away);
  float line = (1.0-free)*exp(-abs(d0)/((0.0075*len + 0.0012)*mix(0.6, 1.5, soft)))*(0.65 + 0.35*m)*mix(1.0, 0.35, soft*soft);
  float halo = exp(-max(d0, 0.0)/haloW)*0.5;

  float hot = clamp(body*amt, 0.0, 1.0);
  // low softness gathers the light into clean drawn shapes
  hot = mix(smoothstep(0.22, 0.62, hot)*(0.55 + 0.45*hot), hot, smoothstep(0.0, 0.45, soft))*mix(1.0, air, 1.0-free);
  vec3 glow = a.edge*smoothstep(0.0, 0.35, hot)*0.50;
  glow = mix(glow, a.mid, smoothstep(0.22, 0.68, hot));
  glow = mix(glow, a.core, smoothstep(0.66, 1.0, hot)*0.8);
  glow = mix(glow, a.core, clamp(line*0.85*amt, 0.0, 0.92));
  vec3 spill = clamp(a.mid*halo*(0.22 + 1.35*pic)*amt, 0.0, 1.0);
  vec3 outer = 1.0 - (1.0-glow)*(1.0-spill);
  float cover = 0.55*smoothstep(0.05, 0.6, hot);

  float rimW = mix(0.016*len*mix(0.7, 1.5, soft) + 0.002, 0.42*girth*mix(0.6, 1.0, smoothstep(0.0, 0.45, soft))*(1.0 + 1.1*blur), free);
  float rim = exp(min(mix(body0, d0, free), 0.0)/rimW)*(0.55 + 0.45*m);
  vec3 inner = mix(a.mid, a.core, 0.35*rim)*rim*(0.30 + 0.9*dot(pic, vec3(0.333)))*min(amt, 1.2)*mix(1.0, 0.45, a.dial[3]);
  float inside = 1.0 - smoothstep(-0.0016, 0.0016, mix(body0, d0, free));

  // with no subject the middle stays see-through: the shell only thins out inwards and lights what it wraps
  float thin = exp(1.7*min(d0, 0.0)/rimW);
  float hollow = clamp(hot*thin*1.05 + inside*(0.35 + 0.65*m)*mix(0.42, 0.20, big01)*(1.0 - 0.8*a.dial[3])*min(amt, 1.0), 0.0, 1.0);
  vec3 veil = a.edge*smoothstep(0.0, 0.35, hollow)*0.50;
  veil = mix(veil, a.mid, smoothstep(0.20, 0.72, hollow));
  veil = mix(veil, a.core, smoothstep(0.60, 1.0, hollow)*0.85);
  // a second, fainter skin further out: what tells an aura from a fire
  float ring = exp(-abs(d0 - 0.42*girth*(1.0 + 0.25*beat))/(0.10*girth*mix(0.6, 1.8, soft)))*(0.35 + 0.65*m)*(0.6 + 0.4*lee);
  veil = 1.0 - (1.0-veil)*(1.0 - clamp(a.mid*ring*0.34*amt, 0.0, 1.0));
  veil = 1.0 - (1.0-veil)*(1.0 - clamp(spill*1.25, 0.0, 1.0));

  vec3 rgb = mix(mix(outer, inner, inside), veil, free);
  float alpha = mix(cover*(1.0-inside), 0.50*smoothstep(0.05, 0.6, hollow), free);
  return clamp(vec4(rgb, alpha), 0.0, 1.0)*mask;
}
