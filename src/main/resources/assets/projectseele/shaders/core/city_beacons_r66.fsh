#version 330 core
uniform sampler2D lod, nativeDepth;
uniform mat4 projection;
uniform bool haveLod;
uniform vec2 lodTransform;
uniform vec4 viewport;
in float glow, viewZ;
out vec4 colour;
float depthAt(float z){return .5*(1.-projection[2][2]+projection[3][2]/z);}
void main(){
    float r=length(gl_PointCoord-vec2(.5))*2.;
    if(r>=1.)discard;
    vec2 uv=(gl_FragCoord.xy-viewport.xy)/viewport.zw;
    // A lamp half a block above its roof edge: only geometry a block or more in front hides it.
    float front=max(viewZ-1.,.05);
    float native=texture(nativeDepth,uv).r;
    if(native<1. && depthAt(viewZ+1.)>=native)discard;
    if(haveLod){
        float d=texture(lod,uv).r;
        if(d<1. && depthAt(front)>lodTransform.x*d+lodTransform.y+.00000009)discard;
    }
    gl_FragDepth=front/(front+256.);
    vec3 rgb=mix(vec3(1.,.32,.22),vec3(1.,.07,.03),smoothstep(0.,.55,r));
    // Premultiplied with zero alpha: the skyline composite adds it over the scene.
    colour=vec4(rgb*glow*(1.-smoothstep(.25,1.,r)),0.);
}
