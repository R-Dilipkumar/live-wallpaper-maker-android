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
// Things carried by the wind along the arrow: a few big blurred ones close by, many small sharp ones far away; each flutters sideways,
// turns over in the air (seen thin, then broad) and takes the light of the scene. Own code.
vec2 petals_warp(vec2 p, Path a){ return vec2(0.); }
vec4 petals_paint(vec2 p, Path a, vec3 pic){
  float wide=2.1*a.width; if(a.t<-.02||a.t>1.02||abs(a.across)>wide) return vec4(0.); vec3 c=vec3(0.); float cover=0.;
  for(int L=0;L<3;L++){ float l=2.-float(L), depth=mix(1.,mix(.6,2.,l*.5),a.dial[6]), cell=a.width*mix(.24,.95,a.dial[1])*depth, K=max(2.,floor(a.len/cell*(.7+.12*l)+.5)), go=K*a.dial[3]*uT;
    vec2 q=vec2(a.along/cell-go+l*.31,a.across/cell+l*.47+a.seed); q.x+=.5*mod(floor(q.y),2.); vec2 id=floor(q), f=fract(q)-.5;
    float key=floor(mod(id.x+.5,K))*11.9+floor(mod(id.y+.5,89.))*5.3+l*23.1+a.seed*2.9, h=hash(key), h2=hash(key+3.1), h3=hash(key+8.7); if(h>mix(.10,.92,a.dial[0])) continue;
    float t=(id.x+.5-.5*mod(id.y,2.)+go-l*.31)*cell/a.len, ends=smoothstep(.0,.14,t)*(1.-smoothstep(.84,1.,t)), off=(id.y+.5-l*.47-a.seed)*cell/wide; ends*=1.-smoothstep(.62,.95,abs(off)); if(ends<=0.) continue;
    vec2 at=vec2(h2-.5,h3-.5)*.30+a.dial[4]*.17*vec2(sin(TAU*(t*2.3+h)),sin(TAU*(t*3.1+h2))); f-=at; float r=.19*mix(.65,1.,h3), an=TAU*(h2+a.dial[5]*(h-.5)*3.*t)+a.dial[4]*.8*sin(TAU*(t*2.+h3));
    float ca=cos(an), sa=sin(an); vec2 z=mat2(ca,-sa,sa,ca)*f/r; float turn=mix(1.,.22+.78*abs(cos(TAU*(t*2.2*(.6+h)+h3))),a.dial[5]), blur=mix(.05,.55,smoothstep(1.3,2.,depth))+.0012/(cell*r); float m, shade=1.; vec3 col;
    if(a.dial[2]<.5){ z.x/=turn; float d=length(vec2(z.x*1.35/(1.-.32*z.y),z.y))-.95+.22*exp(-z.x*z.x*22.)*smoothstep(.4,1.,z.y); m=1.-smoothstep(-blur,blur,d); shade=.72+.3*turn+.12*z.y; col=mix(a.edge,mix(a.mid,a.core,smoothstep(-.6,1.,z.y)),smoothstep(-1.,-.1,z.y)); }
    else if(a.dial[2]<1.5){ z.x/=turn; float d=abs(z.x)*1.9-(1.-z.y*z.y)*(.95+.12*cos(z.y*22.)); m=(1.-smoothstep(-blur,blur,d))*step(abs(z.y),1.); shade=.7+.35*turn-.22*exp(-abs(z.x)*16.); col=mix(a.edge,mix(a.mid,a.core,h*.45),.35+.65*h2); }
    else if(a.dial[2]<2.5){ m=exp(-dot(z,z)*mix(3.,1.3,clamp(blur*1.6,0.,1.))); col=mix(a.mid,a.core,m); }
    else { float beat=.5+.5*sin(TAU*(uT*a.dial[3]*2.+h*7.)); beat*=beat; float g=exp(-dot(z,z)*7.); m=0.; vec3 add=(a.core*g*1.2+a.mid*.9*exp(-length(z)*1.7))*(.12+.88*beat)*ends*(1.-smoothstep(1.6,2.3,length(z))); c=1.-(1.-c)*(1.-clamp(add,0.,1.)); col=a.core; }
    float al=m*ends*mix(1.,.72,smoothstep(1.3,2.,depth)); vec3 lit=col*shade*mix(vec3(1.),.45+1.1*pic,.30); if(a.dial[2]>1.5) lit=max(lit,pic); // snow never darkens a bright picture
    c=mix(c,clamp(lit,0.,1.),al); cover=cover+(1.-cover)*al; }
  // The engine joins cover and light by screen, which leaves grey rings on white; this asks for a plain layer on top instead.
  vec3 left=pic*(1.-cover), want=min(left+c,1.); c=1.-(1.-want)/max(1.-left,.002);
  return vec4(clamp(c,0.,1.),cover);
}

vec3 lit(vec2 p){ return picture(p)*min(1.,1.+uTone); } // a dark effect casts no light on the picture around it
vec4 toned(vec4 c){ c=clamp(c,0.,1.); if(uTone<0.){ float m=max(c.r,max(c.g,c.b)), body=smoothstep(.35,.8,m); c.a=max(c.a,body*-uTone); c.rgb*=mix(1.,.14*body,-uTone); /* only the body turns to ink, its faint glow just goes */ } else c.rgb=min(c.rgb*(1.+1.3*uTone),1.); return c; }
vec4 tonedPlace(vec4 c, vec3 pic, float here){ c=clamp(c,0.,1.); if(uTone<0.){ float q=1.+.6*uTone*here; c.a=1.-(1.-c.a)*q; c.rgb*=q; } else c.rgb+=(1.-c.rgb)*pic*.7*uTone*here; return c; }
vec4 finish(vec4 c, vec2 p){ c*=uGain*erased(p).y; if(uBehind>.5) c*=smoothstep(-.002,.004,subject(p)); return clamp(c,0.,1.); }
void main(){ Path a=makePath(vP); if(uDist>uArrow.w){ oC=vec4(0.); return; } oC=finish(toned(petals_paint(vP,a,lit(vP))),vP); }