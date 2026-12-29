//{"id":"ribbon","name":"Silk ribbon","example":[[[0.6,0.92],[0.2,0.8],[0.26,0.62],[0.72,0.45],[0.78,0.28],[0.45,0.12]]],"dials":[{"name":"Ribbons","min":1,"max":4,"value":2,"step":1},{"name":"Width","min":0,"max":1,"value":0.5,"main":1},{"name":"Threads","min":0,"max":1,"value":0.45,"main":1},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1},{"name":"Twist","min":0,"max":1,"value":0.5,"in":"Move"},{"name":"Softness","min":0,"max":1,"value":0.35},{"name":"Brightness","min":0,"max":1,"value":0.55}],"colors":["#ffffff","#b78bff","#ff7ac8"],"palettes":[["#ffffff","#b78bff","#ff7ac8"],["#f2fffb","#4de8d0","#4a7bff"],["#fff8e0","#ffcf66","#ff7a4a"],["#eaffea","#78f08a","#2ac7c0"],["#ffffff","#cfd8ff","#8fa3e8"]],"styles":[{"name":"Silk veil","dials":[2,0.6,0.1,1,0.45,0.55,0.55],"colors":["#ffffff","#b78bff","#ff7ac8"]},{"name":"Threads","dials":[3,0.55,1,1,0.7,0.1,0.6],"colors":["#f2fffb","#4de8d0","#4a7bff"]},{"name":"Northern light","dials":[4,1,0.25,1,0.25,1,0.5],"colors":["#eaffea","#78f08a","#2ac7c0"]},{"name":"Gold trail","dials":[1,0.3,0.6,2,0.9,0.15,0.8],"colors":["#fff8e0","#ffcf66","#ff7a4a"]}],"lay":"lanes","fill":3,"dir":-75}
// A see-through sheet that twists: broad and pale where it faces us, a bright line where it is seen edge-on. Two colours, one per side.
// Smooth and slow everywhere; no corners and no flashes, so it is the opposite of lightning. Own code, no noise calls.
vec2 ribbon_warp(vec2 p, Path a){ return vec2(0.); }
vec4 ribbon_paint(vec2 p, Path a, vec3 pic){
  if(a.t<-.04||a.t>1.04) return vec4(0.); float w=a.width*mix(.22,1.25,a.dial[1]); if(abs(a.across)>1.75*w) return vec4(0.);
  float ends=smoothstep(-.03,.22,a.t)*(1.-smoothstep(.62,1.03,a.t)), sp=a.dial[3]*uT; if(ends<=0.) return vec4(0.);
  float taper=mix(.35,1.,smoothstep(0.,.4,a.t)); w*=taper; float soft=a.dial[5], y=a.across; vec3 light=vec3(0.); float cover=0.;
  for(int i=0;i<4;i++){ if(float(i)>=a.dial[0]) break; float k=float(i), h=hash(a.seed*3.1+k*7.3), h2=hash(a.seed*1.7+k*3.9+2.);
    float s=a.t*mix(.7,2.6,a.dial[4])*(.75+.5*h), q=TAU*(s-sp+h);
    float mid=.42*w*sin(TAU*(s*.6-sp+h2)), wind=sin(q), half1=.60*w*(.8+.3*h2)*sign(wind+1e-5)*sqrt(wind*wind*.93+.07), half2=.45*w*sin(TAU*(s*1.4-2.*sp+h2*2.));
    half1=abs(half1); float e1=mid+half1+half2*.5, e2=mid-half1+half2*.5, lo=e2, hi=e1, span=hi-lo;
    float fe=.0012+mix(.02,1.1,soft)*w*.5, inside=smoothstep(-fe*.5,fe,y-lo)*smoothstep(-fe*.5,fe,hi-y);
    float u=clamp((y-lo)/(span+1e-4),0.,1.), dens=.42*w/(span+.10*w);
    float count=6.+3.*h, line=pow(.5+.5*cos(TAU*u*count),5.), show=smoothstep(.0015,.006,span/count);
    float body=inside*dens*mix(1.,mix(1.,.22+2.6*line,show),a.dial[2]);
    float rim=(exp(-abs(y-e1)/(.0014+.09*soft*w))+exp(-abs(y-e2)/(.0014+.09*soft*w)))*.42*mix(1.3,.12,soft);
    float side=smoothstep(-.5,.5,wind); vec3 tint=mix(a.edge,a.mid,clamp(side*.7+.3*u,0.,1.));
    float run=.72+.28*sin(TAU*(a.t*1.5-sp*2.+h*3.)), lum=(body*.85+rim)*run;
    light=1.-(1.-light)*(1.-clamp(mix(tint,a.core,smoothstep(.45,1.3,lum))*lum*mix(.45,1.5,a.dial[6]),0.,1.)); cover=max(cover,body*.35); }
  float air=exp(-y*y/(w*w*.9))*(1.-smoothstep(1.3*w/taper,1.7*w/taper,abs(y))); light=1.-(1.-light)*(1.-a.mid*air*.16*a.dial[6]*(.3+pic));
  return vec4(light*ends,clamp(cover,0.,.5)*ends);
}
