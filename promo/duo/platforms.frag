#version 330
uniform sampler2D displayMap;
uniform float eye;
uniform int kind;
uniform vec3 frame;
in vec3 p,n,world;
flat in int mat;
out vec4 pixel;
float soft(float x,float d) {return exp(-x*x/(d*d));}
void main(){
    vec3 N=normalize(n);
    vec3 V=normalize(vec3(0,0,eye)-world);
    vec3 R=reflect(-V,N);
    vec2 uv=.5+(p.xy-vec2(0,frame.z))*vec2(1,-1)/frame.xy;
    float beam=R.x-.62*R.y+.7*(uv.x-.5)+.44*(uv.y-.5);
    float spec=.32*soft(beam+.22,.3)+.54*soft(beam-.52,.11)+.22*soft(beam+.7,.06);
    vec3 tint = kind==0 ? vec3(1.,.68,.44) : kind==1 ? vec3(.84,.84,1.) :
                kind==3 ? vec3(1.,.991,.97) : vec3(.84,.9,1.);
    vec3 c=tint*(.47+.17*N.y+.09*N.z+spec-.28*soft(beam+.4,.07));
    if(mat==0){
        if(kind<2 && abs(p.x)>35.65 && abs(abs(p.y)-49.)<.62) c*=.61;
        c+=.35*soft(p.z+.48,.29);
    } else if(mat==1 || mat==3){
        c=vec3(.022,.028,.041)+spec*(mat==1?.105:.026);
    } else if(mat==2){
        // One UV rectangle per display. Geometry follows the original aspect ratio.
        c=texture(displayMap,uv).rgb;
        c+=.04*soft(uv.x+.43*uv.y-.045,.24);
    } else if(mat==4) c=vec3(.018,.047,.096)+.1*spec;
    else if(mat==5){
        c=tint*((kind==3?.63:.42)+.12*uv.x+.22*spec);
        if(N.y<.75) c*=.6+.33*spec;
    } else if(mat==6){
        c=vec3(.105,.11,.125)+.09*spec;
        if(N.y<.8) c*=.51;
    } else if(mat==7) c=tint*((kind==3?.60:.36)+.12*uv.x);
    else if(mat==8) c*=.29;
    else if(mat==9) c*=.62+.12*sin(7.*p.x)*sin(4.*p.z);
    pixel=vec4(c,1.);
}
