//{"id":"dust","name":"Break apart","reach":1.5,"example":[[[0.6,0.575],[0.78,0.47],[0.99,0.3]],[[0.64,0.72],[0.8,0.65],[0.99,0.5]]],"dials":[{"name":"How many pieces","min":0,"max":1,"value":0.8,"main":1},{"name":"Piece size","min":0,"max":1,"value":0.4,"main":1},{"name":"Piece shape","min":0,"max":2,"value":1,"step":1,"labels":["Squares","Shards","Dust"]},{"name":"Speed","min":1,"max":3,"value":1,"step":1,"in":"Move","main":1},{"name":"Spread","min":0,"max":1,"value":0.5,"in":"Move"},{"name":"Tumble","min":0,"max":1,"value":0.6,"in":"Move"},{"name":"Glow","min":0,"max":1,"value":0.2}],"colors":["#fff2d0","#ffae5a","#3a1420"],"palettes":[["#fff2d0","#ffae5a","#3a1420"],["#eaf4ff","#6ab4ff","#101a3a"],["#fbeaff","#c07bff","#1e0f3a"],["#eafff2","#5dffb0","#0c2a24"]],"styles":[{"name":"Shatter","dials":[0.8,0.4,1,1,0.5,0.6,0.2],"colors":["#fff2d0","#ffae5a","#3a1420"]},{"name":"Turn to dust","dials":[1,0.05,2,1,0.7,0.2,0.1],"colors":["#fff2d0","#ffae5a","#3a1420"]},{"name":"Pixels","dials":[0.8,0.5,0,1,0.3,0,0],"colors":["#eaf4ff","#6ab4ff","#101a3a"]},{"name":"Burning ash","dials":[0.8,0.2,1,2,0.8,1,1],"colors":["#fff2d0","#ffae5a","#3a1420"]}],"lay":"lanes","fill":4,"dir":-35}
// The picture itself comes loose at the arrow's start and blows away: every piece carries the colours of the place it left,
// tumbles, shrinks and thins out towards the tip. Big near pieces, small far ones (three depths). Own code.
vec2 dust_warp(vec2 p, Path a){ return vec2(0.); }
vec4 dust_paint(vec2 p, Path a, vec3 pic){
  if(a.t<-.08||a.t>1.2) return vec4(0.); float open=1.+a.dial[4]*1.9*max(a.t,0.), wide=a.width*1.15*open; if(abs(a.across)>wide*1.25) return vec4(0.);
  vec3 c=pic; float glow=0.;
  for(int L=0;L<3;L++){ float l=float(L), cell=max(a.width*mix(.12,.95,a.dial[1])*(1.-.27*l),.0045), K=max(2.,floor(a.len/cell*(.55+.2*l)+.5)), go=K*a.dial[3]*uT;
    vec2 q=vec2(a.along/cell-go+l*.37,a.across/(cell*open)+l*.41+a.seed); vec2 id=floor(q), f=fract(q)-.5; f.y*=open;
    float key=floor(mod(id.x+.5,K))*13.17+floor(mod(id.y+.5,97.))*7.31+l*31.7+a.seed*3.3, h=hash(key), h2=hash(key+5.7), h3=hash(key+11.3);
    float t=((id.x+.5+go-l*.37)*cell)/a.len; if(t<-.06||t>1.12) continue;
    float edge=1.-pow(abs((id.y+.5-l*.41-a.seed)*cell/(a.width*1.15)),2.5); float keep=mix(.25,1.,a.dial[0])*edge*(1.-.72*smoothstep(.05,1.05,t))*smoothstep(-.06,.05,t);
    float alive=smoothstep(0.,.09,keep-h); if(alive<=0.) continue;
    f-=(vec2(h2,h3)-.5)*mix(.08,.2,a.dial[5])*vec2(1.,open); float an=TAU*(h2+(h3-.5)*2.4*a.dial[5]*t), ca=cos(an), sa=sin(an); f=mat2(ca,-sa,sa,ca)*f;
    f.x/=mix(1.,.35+.65*abs(cos(TAU*(h+t*1.6))),a.dial[5]);
    float r=.36*pow(clamp(1.08-t,0.,1.),.65)*mix(.5,1.,h2)*alive, d;
    if(a.dial[2]<.5) d=max(abs(f.x),abs(f.y))-r*.82; else if(a.dial[2]<1.5) d=max(dot(f,vec2(.87,.5)),max(dot(f,vec2(-.82,.57)),-f.y*mix(.8,1.3,h)))-r*.62; else d=length(f)-r*.6;
    float px=.0011/cell, m=1.-smoothstep(-px,px,d); if(m<=0.) continue;
    vec2 from=p-a.dir*clamp(t,0.,1.)*a.len*.82-vec2(-a.dir.y,a.dir.x)*a.across*(1.-1./open);
    vec3 col=picture(from)*mix(.78,1.18,h3); float hot=a.dial[6]*smoothstep(-.35,.0,d/r)*mix(.4,1.,h);
    col=mix(col,a.mid,hot*.75)+a.core*hot*.35*(1.-t); c=mix(c,col,m); glow=max(glow,m*a.dial[6]*(1.-t)); }
  vec4 o=repaint(pic,clamp(c,0.,1.)); float air=a.dial[6]*.22*exp(-abs(a.across)/(a.width*.8))*smoothstep(-.05,.1,a.t)*(1.-smoothstep(.2,.9,a.t))*(1.-smoothstep(wide*.7,wide*1.2,abs(a.across)));
  o.rgb=1.-(1.-o.rgb)*(1.-a.mid*air*(.4+pic)); return o;
}
