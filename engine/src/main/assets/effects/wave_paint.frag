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

struct Field { vec2 dir; float phase, cover, amount, size, side, share; float dial[8]; vec3 core; vec3 mid; vec3 edge; };
uniform vec4 uE0[32], uE1[32]; uniform float uMine[32]; uniform int uECount; uniform float uSize; uniform float uDial[8]; uniform vec3 uCol[3];
Field makeField(vec2 p){
  Field f; for(int i=0;i<8;i++) f.dial[i]=uDial[i]; f.core=uCol[0]; f.mid=uCol[1]; f.edge=uCol[2]; f.size=uSize;
  float total=1e-6, open=1.; vec2 dir=vec2(0.); float ph=0., am=0., side=0., mine=0.;
  for(int i=0;i<32;i++){ if(i>=uECount) break;
    vec2 e=uE0[i].zw-uE0[i].xy, w=p-uE0[i].xy; float len=max(length(e),1e-5); vec2 d=e/len; float s=dot(w,d), r=uE1[i].y;
    vec2 off=w-d*clamp(s,0.,len); float u=dot(off,off)/(r*r); if(u>=1.) continue;
    float k=(1.-u); k*=k; float g=k*exp(-3.*u)+1e-5*k;
    dir+=g*d; ph+=g*(s+uE1[i].x); am+=g*abs(uE1[i].z); side+=g*uE1[i].w; mine+=g*uMine[i]; total+=g; open*=1.-k; }
  f.cover=1.-open; f.phase=ph/total; f.amount=am/total; f.side=side/total; f.share=mine/total; float m=length(dir)/total; f.dir=normalize(dir+vec2(1e-6,0.)); f.cover*=smoothstep(.0,.5,m); return f;
}

#line 1
// What makes cloth in wind look real: folds with a lit and a dark side travel through it (light and shade, not only bending);
// rounded crests and narrow valleys; small wrinkles ride on big folds; gusts bend the fold lines; the hem swings, the held side doesn't.
// All arrows together make one direction and one shared beat, so a row of arrows on a dress moves as one piece of cloth.
// Idea only: garments need moving surface normals, not a constant stream (Bertiche et al., CycleNet, CVPR 2023). Own code.
struct wave_Fold { float height, slope, env, len; };
wave_Fold wave_fold(vec2 p, Field f){
  wave_Fold w; w.len=clamp(f.size*mix(.28,1.5,f.dial[0]),.03,.7);
  float s=f.side*subject(p); w.env=smoothstep(0.,.75,f.cover)*smoothstep(-.02,.004,s)*f.amount;
  w.height=0.; w.slope=0.; if(w.env<=0.) return w;
  float turn=uT*f.dial[3]; vec2 g;
  float gust=psrdnoise(p*.55/w.len+3.7,vec2(0.),TAU*uT,g), fine=psrdnoise(p*1.5/w.len+9.1,vec2(0.),TAU*uT*2.,g);
  float x=f.phase/w.len+f.dial[6]*(.42*gust+.10*fine);
  float a=TAU*(x-turn), b=TAU*(2.27*x-2.*turn)+1.9*gust, c=TAU*(4.1*x-3.*turn)+3.*fine;
  a+=.55*sin(a); float k=f.dial[5];
  w.height=sin(a)+k*(.34*sin(b)+.15*sin(c)); w.slope=cos(a)*(1.+.55*cos(a))*.8+k*(.62*cos(b)+.45*cos(c));
  w.env*=1.+.35*f.dial[6]*gust; return w;
}
vec2 wave_warp(vec2 p, Field f){
  wave_Fold w=wave_fold(p,f); if(w.env<=0.) return vec2(0.);
  float size=w.len*mix(.03,.23,f.dial[1])*w.env; vec2 n=vec2(-f.dir.y,f.dir.x);
  return n*w.height*size*mix(.15,1.,f.dial[4])-f.dir*clamp(w.slope,-1.6,1.6)*size*mix(.42,.16,f.dial[4]);
}
vec4 wave_paint(vec2 p, Field f, vec3 pic){
  if(f.dial[2]<=0.) return vec4(0.); wave_Fold w=wave_fold(p,f); if(w.env<=0.) return vec4(0.);
  float s=f.side*subject(p), k=dot(f.dir,vec2(-.6,-.8)); k/=sqrt(k*k+.12);
  float lit=w.slope*k*.75, amt=f.dial[2]*min(w.env,1.3)*smoothstep(-.004,.006,s)*mix(.55,1.,f.dial[1]);
  float dark=clamp(max(-lit,0.)*.62+max(-w.height-.35,0.)*.28,0.,.8)*amt, up=max(lit,0.);
  float lum=dot(pic,vec3(.3,.59,.11));
  vec3 sheen=f.mid*up*up*.09*(1.-smoothstep(.0,.35,lum)); // black cloth would show no folds at all
  vec3 light=(pic*up*.62*f.mid+sheen)*amt+f.core*pow(clamp(up*.8,0.,1.),5.)*(.10+.55*lum)*amt;
  return vec4(light+f.edge*dark*.12,dark);
}

vec3 lit(vec2 p){ return picture(p)*min(1.,1.+uTone); } // a dark effect casts no light on the picture around it
vec4 toned(vec4 c){ c=clamp(c,0.,1.); if(uTone<0.){ float m=max(c.r,max(c.g,c.b)), body=smoothstep(.35,.8,m); c.a=max(c.a,body*-uTone); c.rgb*=mix(1.,.14*body,-uTone); /* only the body turns to ink, its faint glow just goes */ } else c.rgb=min(c.rgb*(1.+1.3*uTone),1.); return c; }
vec4 tonedPlace(vec4 c, vec3 pic, float here){ c=clamp(c,0.,1.); if(uTone<0.){ float q=1.+.6*uTone*here; c.a=1.-(1.-c.a)*q; c.rgb*=q; } else c.rgb+=(1.-c.rgb)*pic*.7*uTone*here; return c; }
vec4 finish(vec4 c, vec2 p){ c*=uGain*erased(p).y; if(uBehind>.5) c*=smoothstep(-.002,.004,subject(p)); return clamp(c,0.,1.); }
void main(){ Field f=makeField(vP); if(f.cover<=0.||f.share<=0.){ oC=vec4(0.); return; } vec3 pic=picture(vP); oC=finish(tonedPlace(wave_paint(vP,f,pic),pic,smoothstep(.05,.7,f.cover)),vP)*f.share; }