//{"id":"hover","name":"Float","moves":1,"nofat":1,"reach":9,"needs":"outline","shape":{"over":1},"example":[[[0.5,0.86],[0.5,0.44]]],"dials":[{"name":"How far","min":0,"max":1,"value":0.5,"in":"Move","main":1},{"name":"Speed","min":1,"max":4,"value":1,"step":1,"in":"Move","main":1},{"name":"Motion","min":0,"max":2,"value":0,"step":1,"labels":["Up and down","Breathe","Sway"],"in":"Move","main":1},{"name":"Depth","min":0,"max":1,"value":0.5},{"name":"Soft surroundings","min":0,"max":1,"value":0.5}],"colors":["#ffffff","#ffffff","#ffffff"],"palettes":[["#ffffff","#ffffff","#ffffff"],["#ffffff","#ffffff","#ffffff"],["#ffffff","#ffffff","#ffffff"]],"styles":[{"name":"Floating","dials":[0.5,1,0,0.5,0.5],"colors":["#ffffff","#ffffff","#ffffff"]},{"name":"Breathing","dials":[0.4,1,1,0,0.4],"colors":["#ffffff","#ffffff","#ffffff"]},{"name":"Swaying","dials":[0.45,1,2,0.2,0.5],"colors":["#ffffff","#ffffff","#ffffff"]},{"name":"Deep parallax","dials":[0.8,1,0,1,0.6],"colors":["#ffffff","#ffffff","#ffffff"]}],"lay":"outline","fill":0,"dir":-90,"way":"brush"}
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
