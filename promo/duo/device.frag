#version 330
in vec3 local, world, N, book;
uniform float eye, maxBlur;
uniform bool fixedImages;
uniform vec3 uiFrame;
flat in int mat;
uniform sampler2D cover, inside;
uniform float opening;
out vec4 color;

float box(vec2 p,vec2 halfSize,float radius) {
    vec2 d=abs(p)-halfSize+radius;
    return length(max(d,0.))+min(max(d.x,d.y),0.)-radius;
}
float band(float x,float width){return exp(-x*x/(width*width));}
float mask(float d){return 1.-smoothstep(-.065,.065,d);}

// Strip lights and black flags, evaluated in the reflection direction.
vec3 titanium(vec3 n,vec3 r) {
    vec3 q = r+.004*world;
    float v = .5*q.x-.83*q.y+.25*q.z;
    float key = band(v-.18,.35)+.7*band(v+.89,.17);
    float rim = band(q.x+.45*q.y-.49,.075)+band(v+.29,.045);
    vec3 metal = vec3(.40,.415,.45)+vec3(.40,.39,.36)*key+.38*rim;
    metal *= 1.-.59*band(v+.47,.10)-.46*band(q.z-.63,.16);
    metal += .17*n.y+.10*n.z;
    return metal;
}
// Each screen is a moving aperture onto one flat, right-aligned canvas.
// The sensor hole, reflections, bezel and thickness remain on the real glass.
vec3 filtered(sampler2D img, vec2 uv, float radius) {
    vec2 size = vec2(textureSize(img,0));
    vec2 xy = uv*size;
    if(radius < .65) {
        vec2 border = min(xy,size-xy);
        float aa = clamp(min(border.x,border.y)+.5,0.,1.);
        return aa*textureLod(img,uv,0.).rgb;
    }
    // A Gaussian quadrature on the mip pyramid. Filter the coverage
    // with the image, so the portions outside the screen contribute black.
    float stepPx = radius*.50;
    float lod = max(0.,log2(stepPx*1.12));
    float filterWidth = max(1.,stepPx);
    const float k[5] = float[5](.0625,.25,.375,.25,.0625);
    vec3 sum = vec3(0.);
    for(int j=0;j<5;j++) for(int i=0;i<5;i++) {
        vec2 tap = xy+vec2(i-2,j-2)*stepPx;
        vec2 insidePx = clamp(min(tap,size-tap)/filterWidth+.5,0.,1.);
        sum += k[i]*k[j]*insidePx.x*insidePx.y*textureLod(img,tap/size,lod).rgb;
    }
    return sum;
}

vec3 linkedDisplay(bool outer, vec2 physical) {
    vec2 plane = book.xy*(eye/(eye-book.z));
    vec2 uv = vec2(1.+(plane.x-uiFrame.x)/uiFrame.y, .5-plane.y/uiFrame.z);
    float coverX = 1.+(uv.x-1.)*951./466.;
    // Opposite gradients: the cover loses detail at the leading edge,
    // the inside recovers focus from the spine towards the left edge.
    float phase = outer ? opening : 1.-opening;
    float strength = smoothstep(0.,.5,phase);
    float reach = outer ? coverX : 1.-2.*uv.x;
    // Keep a small physical edge contribution when barely any projected
    // area remains. This prevents a flash of sharp text at grazing incidence.
    float distanceFromHinge = outer ? physical.x : 1.-2.*physical.x;
    float edge = clamp(max(reach,distanceFromHinge*.64),0.,1.);
    float blur = strength*pow(edge,1.35);
    float dim = strength*pow(max(0.,(edge-.2)/.8),1.35);
    vec3 pixel = filtered(inside,uv,maxBlur*blur);
    // Round only the visible compact header. Withdraw this corner before
    // the cover starts to expose the bleed left of the compact viewport.
    if(!fixedImages && outer && opening < .21) {
        float radius = 38.*(1.-smoothstep(.015,.21,opening));
        vec2 delta = vec2(coverX*466.,460.-uv.y*678.);
        float cut = length(max(vec2(radius)-delta,0.))-radius;
        if(delta.y >= 0. && delta.x < radius)
            pixel = mix(pixel,vec3(242.,242.,247.)/255.,smoothstep(0.,.75,cut));
    }
    if(fixedImages && opening < .68) {
        vec3 compact = filtered(cover,vec2(coverX,uv.y),maxBlur*blur);
        pixel = mix(compact,pixel,smoothstep(.475,.68,opening));
    }
    float power = outer ? 1.-smoothstep(.49,.54,opening) : smoothstep(0.,.075,opening);
    return pixel * (1.-min(1.,dim*2.)) * power;
}

vec3 glass(bool outer,vec2 p,float view,vec3 r) {
    float edge = box(p,outer?vec2(40.23,58.24):vec2(81.66,58.26),
                     outer && p.x<0. ? .78 : 11.88);
    if(edge>0.) discard;
    vec2 dims = outer?vec2(77.22,112.35):vec2(157.72,110.95);
    vec2 uv = vec2(.5)+p*vec2(1,-1)/dims;
    float panel = box(p,dims*.5,outer && p.x<0.?1.1:10.2);
    vec3 ui = linkedDisplay(outer,uv);
    vec3 c = mix(vec3(.027,.031,.044),ui*(.94+.06*view),mask(panel));
    // Softbox reflection, dielectric grazing highlights and glass bevel.
    float sweep = r.x+.35*r.y+world.x*.005+world.y*.001;
    float glint = .14*band(sweep+.68,.32)+.07*band(sweep-.91,.18);
    float f = pow(1.-view,3.);
    c = mix(c,vec3(.8,.87,.99),glint*(outer?1.:.42)+.16*f);
    c += band(edge+.22,.105)*(.16+.16*r.y);
    if(!outer) {
        float fold = 1.-smoothstep(.60,1.,opening);
        c *= 1.-fold*.15*band(p.x,2.1);
        c += fold*.05*band(p.x-1.9,1.45);
    } else {
        vec2 lens = p-vec2(30.65,48.35);
        float d = length(lens);
        vec3 optic = vec3(.016,.019,.026)+vec3(.025,.04,.08)*band(d-1.25,.32);
        optic += vec3(.10,.14,.20)*band(length(lens+vec2(.46,.38)),.43);
        optic += .09*band(d-2.94,.095);
        c = mix(c,optic,mask(d-3.07));
    }
    return c;
}
void main() {
    vec3 n=normalize(N);
    vec3 v=normalize(vec3(0,0,eye)-world);
    float facing = dot(n,v);
    vec3 r=reflect(-v,n);
    vec3 c=titanium(n,r);
    if(mat==1 || (mat==2 && local.z < -5.195)){
        if(facing<=0.) discard;
        bool outer = mat==2;
        vec2 p = outer ? vec2(-local.x-41.54,local.y) : local.xy;
        c=glass(outer,p,clamp(facing,0.,1.),r);
    } else if(mat==0){
        // Insulating breaks, sapphire trim, speaker perforations and USB-C.
        if(abs(local.x)>81.9 && abs(abs(local.y)-44.)<.58) c=mix(c,vec3(.67),.8);
        if(abs(local.y)>58.6 && abs(abs(local.x)-14.)<.55) c=mix(c,vec3(.69),.8);
        if(local.z>-.42) c*=.38;
        if(local.z < -4.87) c*=.58;
        if(local.y < -58.85 && local.x>0.){
            vec2 p=vec2(local.x-42.,local.z+2.6);
            float d=box(p,vec2(5.1,1.53),1.4);
            c=mix(c,vec3(.09),mask(d));
            c=mix(c,vec3(.43),mask(box(p,vec2(3.45,.32),.22)));
            if(abs(p.x)>10. && abs(p.x)<23.)
                c *= 1.-.9*mask(length(vec2(mod(p.x+1.1,2.2)-1.1,p.y))-.63);
        }
    } else if(mat==3) c=.28*c+vec3(.60,.61,.63);
    else if(mat==4) c*=.69;
    else if(mat==5) c*=.07;
    else if(mat==6) c*=.85;
    color=vec4(clamp(c,0.,1.),1.);
}
