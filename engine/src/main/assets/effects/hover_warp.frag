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
// The outlined character moves as one solid piece along the arrow and back; the background gives way softly around it and drifts
// the other way, which is what the eye reads as depth. No hole has to be filled, because the surroundings stretch by a small amount.
// Without an outline, the area around the arrow moves instead. The movement never bends the character itself. Own code, no noise calls.
float hover_edge(vec2 p, Path a){ float s=subject(p); return s<900. ? s : uDist-.75*a.width; }
vec2 hover_warp(vec2 p, Path a){
  vec2 d=normalize(a.tip-a.root+1e-5), n=vec2(-d.y,d.x), dims=vec2(min(1.,1./uAspect),min(1.,uAspect)); dims=uAspect>=1.?vec2(1.,uAspect):vec2(1./uAspect,1.);
  float len=distance(a.root,a.tip), turn=TAU*a.dial[1]*uT, beat=sin(turn)+.12*sin(2.*turn+.8), far=mix(.008,.075,a.dial[0])*clamp(len*1.4,.25,1.);
  float s=max(hover_edge(p,a),0.), room=mix(.10,.42,a.dial[4])+far*2.4, near=1.-smoothstep(0.,room,s);
  vec2 mid=mix(a.root,a.tip,.5), move;
  if(a.dial[2]<.5) move=d*beat*far;
  else if(a.dial[2]<1.5) move=(p-mid)*(.5+.5*beat)*far*.75/max(len*.5,.05);
  else { float an=beat*far*1.6; vec2 q=p-a.root; move=vec2(q.x*cos(an)-q.y*sin(an),q.x*sin(an)+q.y*cos(an))-q; }
  // the frame of the picture stays put, so no edge ever shows
  vec2 e=min(p,dims-p); float frame=smoothstep(0.,.16,min(e.x,e.y));
  vec2 back=-(a.dial[2]<.5?d*beat:n*beat*.5)*far*.75*a.dial[3]*frame;
  return -mix(back,move,near);
}
vec4 hover_paint(vec2 p, Path a, vec3 pic){ return vec4(0.); }

void main(){ Path a=makePath(vP); if(uDist>uArrow.w){ oC=vec4(0.); return; } oC=vec4(spare(vP,hover_warp(vP,a)*uGain),0.,0.); }