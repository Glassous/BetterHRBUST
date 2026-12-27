#version 330
in vec3 pos, normal;
in float material;
out vec3 local, world, N, book;
flat out int mat;
uniform float bend, scale;
uniform mat3 rotation;
uniform vec2 pan;
uniform float eye;
const float B = .707;
void main(){
    mat = int(material);
    local = pos;
    float limit = mat == 6 ? .83 : B;
    float u = clamp(pos.x/limit,-1.,1.);
    float a = bend*u;
    float radius = limit/max(bend,.00001);
    float h = pos.z;
    // Keep the outside hinge cover flush when open and tuck it in when shut.
    if(mat == 6) h *= 1.-.58*(1.-u*u)*sin(bend);
    vec2 tangent = vec2(cos(a),sin(a));
    vec2 n = vec2(-tangent.y,tangent.x);
    vec2 arc = bend < .0001 ? vec2(limit*u,0.) : radius*vec2(sin(a),1.-cos(a));
    vec3 p = pos;
    p.xz = arc + tangent*(pos.x-limit*u) + n*h;
    vec3 v = normal;
    v.xz = tangent*normal.x + n*normal.z;
    // Stabilize the right leaf. Its display lies in z=0 for the entire shot.
    mat2 rightFrame = mat2(cos(bend),-sin(bend),sin(bend),cos(bend));
    float arcX = bend < .0001 ? B : B*sin(bend)/bend;
    book = p;
    book.xz = rightFrame*p.xz - vec2(arcX-B,-arcX*tan(.5*bend));
    v.xz = rightFrame*v.xz;
    N = rotation*v;
    world = rotation*book;
    float distance = eye-world.z;
    vec2 xy = (world.xy*eye + pan*distance)*scale/vec2(540.,960.);
    gl_Position = vec4(xy,-world.z,distance);
}
