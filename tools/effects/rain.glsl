//{"id":"rain","name":"Rain","reach":1.5,"shape":{"fat":2.4},"example":[[[0.6,-0.02],[0.42,0.98]]],"dials":[{"name":"How heavy","min":0,"max":1,"value":0.5,"main":1},{"name":"Drop length","min":0,"max":1,"value":0.5,"main":1},{"name":"Speed","min":1,"max":4,"value":2,"step":1,"in":"Move","main":1},{"name":"Drop thickness","min":0,"max":1,"value":0.35},{"name":"Near and far","min":0,"max":1,"value":0.6},{"name":"Mist","min":0,"max":1,"value":0.35},{"name":"Gusts","min":0,"max":1,"value":0.4,"in":"Move"}],"colors":["#ffffff","#cfe0f2","#8fa6c4"],"palettes":[["#ffffff","#cfe0f2","#8fa6c4"],["#fff4e0","#ffd2a0","#b8866a"],["#f0fff6","#9ff0cf","#4a9a8a"],["#fbeaff","#d8a8ff","#7a5ac0"]],"styles":[{"name":"Rainy day","dials":[0.5,0.5,2,0.35,0.6,0.35,0.4],"colors":["#ffffff","#cfe0f2","#8fa6c4"]},{"name":"Drizzle","dials":[0.25,0.2,1,0.2,0.4,0.5,0.2],"colors":["#ffffff","#cfe0f2","#8fa6c4"]},{"name":"Downpour","dials":[1,0.85,4,0.4,0.9,0.6,0.7],"colors":["#ffffff","#cfe0f2","#8fa6c4"]},{"name":"Neon rain","dials":[0.6,0.7,3,0.5,0.7,0.3,0.4],"colors":["#fbeaff","#d8a8ff","#7a5ac0"]}],"lay":"cover","fill":1.45,"dir":100}
// Rain is seen as light, not as water: thin streaks that are bright where the scene behind them is bright and almost vanish in the dark.
// Near drops are long, few, fast and blurred; far drops are short, many and slow, and melt into mist. Gusts thicken and thin the curtain.
// Every drop crosses a whole number of cells per loop, so nothing jumps. Own code, one noise call.
vec2 rain_warp(vec2 p, Path a){ return vec2(0.); }
vec4 rain_paint(vec2 p, Path a, vec3 pic){
  float wide=1.55*a.width; if(a.t<-.03||a.t>1.03||abs(a.across)>wide) return vec4(0.);
  float side=1.-smoothstep(.72*wide,wide,abs(a.across)), ends=smoothstep(-.03,.04,a.t)*(1.-smoothstep(.93,1.03,a.t)); vec2 g;
  float gust=psrdnoise(vec2(a.across/a.width*.9+a.seed,a.t*2.-2.*a.dial[2]*uT),vec2(0.,2.),TAU*uT,g), lum=dot(pic,vec3(.3,.59,.11)); vec3 light=vec3(0.);
  for(int L=0;L<4;L++){ float l=float(L)/3., depth=mix(1.,mix(.55,2.1,l),a.dial[4]);
    float lane=a.len*.0135*depth/uFat, cell=a.len*mix(.10,.34,a.dial[1])*depth, K=max(2.,floor(a.len/cell+.5)); cell=a.len/K;
    float id=floor(a.across/lane+a.seed*7.+l*3.7), h=hash(id*3.17+l*41.+a.seed), h2=hash(id*5.9+l*13.+a.seed*2.);
    float y=a.along/cell+h*17., go=K*a.dial[2]*(1.+floor(l*1.99))*uT, row=floor(y-go), f=fract(y-go), k=hash(floor(mod(row+.5,K))*9.7+id*2.3+l*29.);
    if(k>mix(.10,.80,a.dial[0])*(1.+.7*a.dial[6]*gust)) continue;
    float x=(fract(a.across/lane+a.seed*7.+l*3.7)-.5-(h2-.5)*.5)*lane*uFat, w=mix(.0007,.0030,a.dial[3])*depth;
    float long1=smoothstep(.12,.62,f)*(1.-smoothstep(.80,.88,f)), s=exp(-x*x/(w*w))*long1*mix(.45,1.,k/.8);
    light+=mix(a.edge,mix(a.mid,a.core,f*f),.35+.65*l)*s*mix(.85,.5,l*a.dial[4]); }
  float veil=a.dial[5]*(.10+.05*gust)*(.25+lum); light=light*(.16+1.15*lum)+a.mid*veil;
  return vec4(clamp(light,0.,1.)*side*ends,a.dial[5]*.16*side*ends);
}
