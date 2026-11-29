#version 330 core
layout(location=0) in vec4 anchor; // x, y, z at full height, tower
layout(location=1) in float drop;  // full retraction displacement
uniform mat4 pose, projection;
uniform vec3 eye;
uniform vec4 viewport;
uniform float retraction[100], level[100];
out float glow, viewZ;
void main(){
    int tower=int(anchor.w);
    float power=level[tower];
    vec3 delta=anchor.xyz+vec3(0.,drop*retraction[tower],0.)-eye;
    vec4 clip=projection*pose*vec4(delta,1.);
    if(power<.003 || clip.w<=.5){gl_Position=vec4(2,2,2,1);gl_PointSize=1.;glow=0.;viewZ=1.;return;}
    viewZ=clip.w;
    clip.z=min(clip.z,clip.w*.9999999);
    gl_Position=clip;
    float pixels=viewport.w*projection[1][1]/(2.*clip.w);
    // Obstruction lights read well past their physical size; never smaller than a few pixels.
    gl_PointSize=clamp(pixels*.45,2.8,9.);
    glow=power*(1.-.45*smoothstep(1200.,4200.,length(delta)));
}
