#version 330
in vec3 position,normal;
in float material;
uniform mat3 view;
uniform vec2 center,halfSize;
uniform float eye;
out vec3 p,n,world;
flat out int mat;
void main(){
    mat=int(material);
    p=position;
    world=view*p;
    n=view*normal;
    float w=eye-world.z;
    vec2 clip=(eye*world.xy-center*w)/halfSize;
    gl_Position=vec4(clip,-world.z,w);
}
