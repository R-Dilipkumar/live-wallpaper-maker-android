//{"id":"petals","name":"Petals","reach":1.3,"example":[[[0.02,0.2],[0.45,0.42],[0.98,0.72]]],"shape":{"fat":1.5},"dials":[{"name":"How many","min":0,"max":1,"value":0.5,"main":1},{"name":"Petal size","min":0,"max":1,"value":0.4,"main":1},{"name":"Kind","min":0,"max":3,"value":0,"step":1,"labels":["Petals","Leaves","Snow","Fireflies"],"main":1},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1},{"name":"Flutter","min":0,"max":1,"value":0.6,"in":"Move"},{"name":"Tumble","min":0,"max":1,"value":0.6,"in":"Move"},{"name":"Near and far","min":0,"max":1,"value":0.6}],"colors":["#ffffff","#ffc2d6","#e0688f"],"palettes":[["#ffffff","#ffc2d6","#e0688f"],["#fff0b0","#ff9a3a","#a8380f"],["#ffffff","#e8f2ff","#a8c4ea"],["#fbffd0","#d8ff5a","#4f9a1a"],["#ffffff","#d9c2ff","#7a56d8"]],"styles":[{"name":"Cherry blossom","dials":[0.5,0.4,0,1,0.6,0.6,0.6],"colors":["#ffffff","#ffc2d6","#e0688f"]},{"name":"Autumn leaves","dials":[0.4,0.55,1,1,0.8,1,0.6],"colors":["#fff0b0","#ff9a3a","#a8380f"]},{"name":"Snowfall","dials":[0.9,0.15,2,1,0.35,0,1],"colors":["#ffffff","#e8f2ff","#a8c4ea"]},{"name":"Fireflies","dials":[0.55,0.35,3,1,1,0,0.7],"colors":["#fbffd0","#d8ff5a","#4f9a1a"]}],"lay":"cover","fill":1.9,"dir":40}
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
