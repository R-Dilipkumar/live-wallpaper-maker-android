//{"id":"wave","name":"Cloth wave","kind":"field","moves":1,"radius":0.42,"example":[[[0.585,0.6],[0.615,0.71],[0.63,0.825]],[[0.63,0.6],[0.675,0.7],[0.72,0.8]],[[0.655,0.635],[0.72,0.71],[0.775,0.79]],[[0.58,0.485],[0.65,0.487],[0.725,0.495]]],"dials":[{"name":"Fold size","min":0,"max":1,"value":0.35,"main":1},{"name":"Fold height","min":0,"max":1,"value":0.55,"main":1},{"name":"Light and shade","min":0,"max":1,"value":0.5,"main":1},{"name":"Speed","min":1,"max":6,"value":2,"step":1,"in":"Move","main":1},{"name":"Side to side","min":0,"max":1,"value":0.6,"in":"Move"},{"name":"Small wrinkles","min":0,"max":1,"value":0.4},{"name":"Uneven wind","min":0,"max":1,"value":0.5,"in":"Move"}],"colors":["#fff4dc","#ffe9d2","#120a24"],"palettes":[["#fff4dc","#ffe9d2","#120a24"],["#e8f6ff","#a9d4ff","#071a3a"],["#fff0b8","#ffb458","#3a0f08"],["#ffe3fb","#d59bff","#1f0a3d"]],"styles":[{"name":"Dress in breeze","dials":[0.35,0.55,0.5,2,0.6,0.4,0.5],"colors":["#fff4dc","#ffe9d2","#120a24"]},{"name":"Flag","dials":[0.55,0.9,0.65,4,0.85,0.55,0.3],"colors":["#fff4dc","#ffe9d2","#120a24"]},{"name":"Silk","dials":[0.75,0.6,0.8,1,0.35,0.15,0.6],"colors":["#fff0f6","#ffd2dc","#260a2c"]},{"name":"Hair","dials":[0.2,0.45,0.2,3,1,0.6,0.7],"colors":["#fff0b8","#ffb458","#3a0f08"]}],"exampleErase":[{"pts":[[0.47,0.55],[0.48,0.68]],"size":0.075,"soft":0.6},{"pts":[[0.43,0.85],[0.44,0.74]],"size":0.075,"soft":0.6},{"pts":[[0.54,0.85],[0.52,0.74]],"size":0.075,"soft":0.6},{"pts":[[0.5,0.52],[0.49,0.5]],"size":0.075,"soft":0.6}],"lay":"lanes","fill":4,"dir":80,"way":"brush"}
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
