//{"id":"rings","name":"Ripple rings","reach":1.05,"moves":1,"example":[[[0.2,0.76],[0.5,0.79]],[[0.84,0.69],[0.99,0.7]],[[0.78,0.79],[0.97,0.8]]],"dials":[{"name":"How many rings","min":1,"max":8,"value":4,"step":1,"main":1},{"name":"Ring height","min":0,"max":1,"value":0.55,"main":1},{"name":"Lie flat","min":0,"max":1,"value":0.75},{"name":"Speed","min":1,"max":4,"value":2,"step":1,"in":"Move","main":1},{"name":"Shine","min":0,"max":1,"value":0.55},{"name":"Sharp to soft","min":0,"max":1,"value":0.4},{"name":"Drops in turn","min":0,"max":1,"value":0.5,"in":"Move"}],"colors":["#ffffff","#ffe2c0","#0c1c34"],"palettes":[["#ffffff","#ffe2c0","#0c1c34"],["#f0fbff","#8fdcff","#062a4a"],["#fff0ff","#d59bff","#1c0a3a"],["#f2ffe8","#8dffb0","#06301f"]],"styles":[{"name":"Lake drops","dials":[4,0.55,0.75,2,0.55,0.4,0.5],"colors":["#ffffff","#ffe2c0","#0c1c34"]},{"name":"Shock wave","dials":[1,1,0,1,0.7,0.2,0],"colors":["#f0fbff","#8fdcff","#062a4a"]},{"name":"Calm pond","dials":[6,0.3,0.85,1,0.35,0.9,0.2],"colors":["#ffffff","#ffe2c0","#0c1c34"]},{"name":"Sonar","dials":[3,0.15,0,2,1,0,0],"colors":["#f2ffe8","#8dffb0","#06301f"]}],"lay":"middle","fill":0,"dir":0}
// Rings run out from the start, lie flat like water seen from the side, get lower as they spread; each bends the picture and has a lit and a dark side. Own code.
vec3 rings_wave(vec2 p, Path a){
  float gate=subject(a.root)>0.?smoothstep(.0,.02,subject(p)):1.; if(gate<=0.) return vec3(0.);
  float len=distance(a.root,a.tip)+1e-4; vec2 q=(p-a.root)/len; q.y/=mix(1.,.26,a.dial[2]); float r=length(q); if(r>=1.) return vec3(0.);
  float x=r*a.dial[0]-a.dial[3]*uT, turn=TAU*x, k=mix(2.6,.0,a.dial[5]); float ring=exp(k*(cos(turn)-1.)), slope=-sin(turn)*ring;
  float fade=pow(1.-r,.9)*smoothstep(0.,.10,r), pulse=mix(1.,.5+.5*cos(TAU*(r*.8-uT)),a.dial[6]); vec2 d=q/(r+1e-4); return vec3(d,slope)*vec3(1.,1.,fade*pulse*gate);
}
vec2 rings_warp(vec2 p, Path a){ vec3 w=rings_wave(p,a); float len=distance(a.root,a.tip); vec2 d=w.xy; d.y*=mix(1.,.4,a.dial[2]); return d*w.z*len*mix(.02,.30,a.dial[1])/sqrt(a.dial[0]); }
vec4 rings_paint(vec2 p, Path a, vec3 pic){
  vec3 w=rings_wave(p,a); if(w.z==0.) return vec4(0.); float lit=w.z*dot(w.xy,vec2(-.35,-.94))*3.2, lum=dot(pic,vec3(.3,.59,.11)), s=a.dial[4]*mix(.4,1.,a.dial[1]);
  float up=max(lit,0.); vec3 c=(a.mid*pic*up*.9+a.core*up*up*(.18+.6*lum)+a.mid*abs(w.z)*.10)*s; float dark=clamp(max(-lit,0.)*.55*s,0.,.7); return vec4(c+a.edge*dark*.2,dark);
}
