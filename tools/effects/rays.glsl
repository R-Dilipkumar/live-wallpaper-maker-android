//{"id":"rays","name":"Light rays","reach":1.15,"example":[[[0.74,0.47],[0.5,0.66],[0.25,0.86]]],"dials":[{"name":"How many rays","min":0,"max":1,"value":0.5,"main":1},{"name":"Fan width","min":0,"max":1,"value":0.6,"main":1},{"name":"Brightness","min":0,"max":1,"value":0.55},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1},{"name":"Softness","min":0,"max":1,"value":0.45},{"name":"Floating dust","min":0,"max":1,"value":0.5},{"name":"Source glow","min":0,"max":1,"value":0.5}],"colors":["#fffbe8","#ffd890","#ff9a5a"],"palettes":[["#fffbe8","#ffd890","#ff9a5a"],["#f4faff","#a9d4ff","#5a86ff"],["#f6ffe8","#c6f08a","#4fae6a"],["#fff0ff","#e0a0ff","#8a4aff"]],"styles":[{"name":"Sunbeams","dials":[0.5,0.6,0.55,1,0.45,0.5,0.5],"colors":["#fffbe8","#ffd890","#ff9a5a"]},{"name":"Spotlight","dials":[0,0.2,0.8,1,0.8,0.7,0.8],"colors":["#f4faff","#a9d4ff","#5a86ff"]},{"name":"Through leaves","dials":[1,0.6,0.6,1,0.15,0.8,0],"colors":["#f6ffe8","#c6f08a","#4fae6a"]},{"name":"Holy light","dials":[0.7,1,0.7,2,0.6,0.3,1],"colors":["#fffbe8","#ffd890","#ff9a5a"]}],"lay":"top","fill":0,"dir":90}
// Beams that start at one point, widen and fade: slow breathing gaps between them, brighter where the scene is bright, dust drifting in them. Own code.
vec2 rays_warp(vec2 p, Path a){ return vec2(0.); }
vec4 rays_paint(vec2 p, Path a, vec3 pic){
  vec2 d=normalize(a.tip-a.root+1e-5), n=vec2(-d.y,d.x), q=p-a.root; float len=distance(a.root,a.tip), x=dot(q,d)/len, y=dot(q,n)/len, r=length(q)/len;
  if(r>1.12) return vec4(0.); float fan=mix(.10,.85,a.dial[1])*uFat, u=atan(y,x+.10)/fan, sp=TAU*a.dial[3]*uT; vec2 g;
  float src=a.dial[6]*exp(-r*r/.012)*.9+a.dial[6]*.28*exp(-r/.14)*(1.-smoothstep(.6,1.05,r)); vec3 light=mix(a.mid,a.core,smoothstep(.2,.9,src))*src;
  if(abs(u)<1.&&x>-.09){ float many=mix(1.2,9.,a.dial[0]);
    float n1=psrdnoise(vec2(u*many+a.seed,x*.25),vec2(0.),sp,g), n2=psrdnoise(vec2(u*many*2.3+a.seed*1.7,4.+x*.2),vec2(0.),-sp,g);
    float beam=smoothstep(mix(.25,-.7,a.dial[4]),mix(.55,1.1,a.dial[4]),n1*.65+n2*.35+.12), side=1.-u*u; side*=mix(sqrt(side),side,a.dial[4]);
    float fall=smoothstep(-.09,.07,x)*pow(1.-smoothstep(.0,1.08,r),1.25); float lum=dot(pic,vec3(.3,.59,.11));
    float b=mix(.35,1.,beam)*beam*side*fall*mix(.45,1.9,a.dial[2]); light+=mix(a.edge,mix(a.mid,a.core,beam*.5),fall)*b*(.45+.75*lum);
    if(a.dial[5]>0.) for(int L=0;L<2;L++){ float l=float(L), c=.045+.03*l; vec2 z=vec2(x,y)/c+a.seed; z.x+=.25*sin(TAU*(uT+z.y*.13)); z.y-=3.*uT*a.dial[3]; vec2 id=floor(z), f=fract(z)-.5; float k=hash(floor(mod(id.x+.5,61.))*3.7+floor(mod(id.y+.5,3.))*17.3+l*9.1);
      float s=exp(-dot(f-.5*(vec2(hash(k*91.),hash(k*57.))-.5),f-.5*(vec2(hash(k*91.),hash(k*57.))-.5))/(.006+.012*k)); light+=a.core*s*step(.55,k)*(b+.25*side*fall)*2.4*a.dial[5]*(.6+.4*sin(sp+k*40.)); } }
  return vec4(clamp(light,0.,1.),0.);
}
