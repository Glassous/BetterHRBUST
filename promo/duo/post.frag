#version 330
in vec2 uv;
out vec4 color;
uniform sampler2D layer;
uniform bool transparent;
void main(){
    vec2 p=vec2(uv.x,1.-uv.y);
    vec4 device=textureLod(layer,p,0.);
    if(transparent){
        color=vec4(device.rgb/max(device.a,.00001),device.a);
        return;
    }
    vec2 q=(p-.5)*vec2(1.,1.77778);
    vec3 backdrop=mix(vec3(.036,.061,.129),vec3(.104,.171,.337),
                      exp(-2.6*dot(q,q)));
    vec2 beam=q-vec2(-.29,.26);
    backdrop+=vec3(.047,.104,.20)*exp(-5.5*dot(beam,beam));
    float shadow=textureLod(layer,p+vec2(-.02,.04),6.1).a;
    backdrop*=1.-.48*shadow;
    float grain=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711,.0058388))));
    color=vec4(device.rgb+(1.-device.a)*(backdrop+(grain-.5)/200.),1.);
}
