#version 300 es
layout(location=0) in vec2 q; uniform vec4 uBox; uniform vec2 uDim; uniform float uFlip; out vec2 vP;
void main(){ vP=mix(uBox.xy,uBox.zw,q); vec2 c=vP/uDim*2.-1.; c.y*=uFlip; gl_Position=vec4(c,0.,1.); }