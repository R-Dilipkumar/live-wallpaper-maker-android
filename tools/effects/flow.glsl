//{"id":"flow","name":"Stream","kind":"field","moves":1,"radius":0.5,"example":[[[0.04,0.17],[0.45,0.155],[0.95,0.175]],[[0.04,0.255],[0.5,0.25],[0.95,0.265]],[[0.95,0.72],[0.55,0.735],[0.05,0.72]]],"dials":[{"name":"Distance","min":0.1,"max":0.8,"value":0.42,"in":"Move","main":1},{"name":"Speed","min":1,"max":4,"value":1,"step":1,"in":"Move","main":1},{"name":"Streaks of light","min":0,"max":1,"value":0.22,"main":1},{"name":"Turbulence","min":0,"max":1,"value":0.4,"in":"Move"},{"name":"Stretch","min":0,"max":1,"value":0.35},{"name":"Tint","min":0,"max":1,"value":0}],"colors":["#fff4dc","#bfe4ff","#4a6a9a"],"styles":[{"name":"Natural","dials":[0.42,1,0.22,0.4,0.35,0],"colors":["#fff4dc","#bfe4ff","#4a6a9a"]},{"name":"Rush","dials":[0.3,4,0,0.5,0.35,0],"colors":["#fff4dc","#bfe4ff","#4a6a9a"]},{"name":"Waterfall","dials":[0.65,3,0.75,0.5,0.8,0.15],"colors":["#ffffff","#a8dcff","#2f6f9e"]},{"name":"Clouds","dials":[0.35,1,0.05,0.15,0.1,0],"colors":["#fff0dc","#e6ecf7","#8a93b8"]},{"name":"Enchanted","dials":[0.5,2,0.9,0.9,0.5,0.7],"colors":["#fff0ff","#c79bff","#4b2fa8"]}],"palettes":[["#fff4dc","#bfe4ff","#4a6a9a"],["#ffffff","#a8dcff","#2f6f9e"],["#fff0dc","#ffc9a0","#8a4a6a"],["#fff0ff","#c79bff","#4b2fa8"],["#f2ffd8","#9fe6b4","#1f6a5a"]],"lay":"lanes","fill":4,"dir":0}
// What makes a stream look real: the content travels and never returns; the middle is fastest, the sides drag; long streaks run with it;
// every place has its own beat, so nothing restarts everywhere at once; bank and person stay still.
// Method (ideas only): three reset-and-fade copies with a noise offset (Vlachos, Portal 2, SIGGRAPH 2010), sharp weights against
// ghosting (Burley, JCGT 2019), one direction field from all arrows. Own code. See research/effects/flow.md.
vec2 flow_warp(vec2 p, Field f){ return vec2(0.); }
vec4 flow_paint(vec2 p, Field f, vec3 pic){
  float s=min(f.side*subject(p),max(erased(p).x,0.)), env=smoothstep(.02,.8,f.cover)*smoothstep(0.,.03,s); if(env<=0.) return vec4(0.);
  vec2 g, n=vec2(-f.dir.y,f.dir.x); float turn=uT*f.dial[1], x=f.phase/f.size, y=dot(p,n)/f.size;
  float beat=psrdnoise(p*2.2/f.size+4.3,vec2(0.),0.,g);
  float drift=g.x*cos(TAU*turn)+g.y*sin(TAU*turn); // broad and slow: a fine one cuts teeth into edges
  float lane=psrdnoise(vec2(x*mix(5.,2.,f.dial[4])-2.*turn,y*mix(9.,20.,f.dial[4])),vec2(2.,0.),TAU*turn,g);
  float reach=f.dial[0]*f.size*env*f.amount; reach=reach*s/(.55*reach+s); vec2 sway=n*drift*.010*f.dial[3]*f.size*env;
  float clock=turn+(.25+.25*f.dial[3])*beat; vec3 sum=vec3(0.); float total=1e-5;
  for(int i=0;i<3;i++){ float ph=fract(clock+float(i)/3.); vec2 q=p-f.dir*(ph-.5)*reach+sway;
    vec3 c=picture(q); if(f.dial[4]>.02) c=.5*c+.5*picture(q-f.dir*reach*.06*f.dial[4]);
    float w=pow(1.-abs(2.*ph-1.),6.)*exp(5.*dot(c,vec3(.3,.59,.11))); sum+=c*w; total+=w; }
  vec3 c=sum/total; float lum=dot(c,vec3(.3,.59,.11));
  c=mix(c,lum*mix(f.edge*1.5,f.mid*1.25,smoothstep(.1,.7,lum)),.75*f.dial[5]*env);
  float glint=smoothstep(.05,.85,lane)*smoothstep(.03,.4,lum);
  c*=1.-.22*f.dial[2]*env*smoothstep(0.,.8,-lane);
  c+=glint*env*f.dial[2]*mix(c,f.core*(.25+lum),.6)*(1.-.6*c);
  return repaint(pic,mix(pic,clamp(c,0.,1.),smoothstep(0.,.3,env)));
}
