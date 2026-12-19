package com.solagotchi

import kotlin.math.*

/** Parametric shapes in Pip's local space. The face follows the skull's latitude/longitude. */
internal fun skull(u:Double,v:Double):DoubleArray {
    val a=u-PI
    val s=sin(a); val c=cos(a); val h=sin(v); val w=max(0.0,cos(v))
    val ridge=exp(-((abs(a)-.5)/.41).pow(2))
    val cheek=exp(-((h+.29)/.32).pow(2))
    val x=2.26*w.pow(.54)*(1-.029*h+.069*cheek)*s
    val z=1.73*w.pow(.65)*(1-.026*h+.094*cheek*max(0.0,c).pow(3))*c
    val y=1.59*h+max(0.0,h).pow(2)*(.33*ridge*w.pow(.64)+.11*w*s*s)
    val orbit=.098*exp(-(((abs(a)-.438)/.344).pow(4)+((v-.21)/.52).pow(4)))
    return doubleArrayOf(x+orbit*s,y,z+orbit*c)
}

internal fun trunk(u:Double,v:Double):DoubleArray {
    val h=sin(v)
    val w=cos(v).coerceAtLeast(0.0)
    return doubleArrayOf(1.29*w.pow(.87)*(1-.22*h)*sin(u),1.45*h,1.09*w.pow(.9)*(1-.18*h)*cos(u))
}
internal fun bandana(u:Double,v:Double):DoubleArray {
    val h=sin(v)
    val w=cos(v).coerceAtLeast(0.0)
    return doubleArrayOf(1.4*w.pow(.53)*sin(u),.43*h-.24*max(0.0,cos(u)).pow(4)*(1-h),1.34*w.pow(.6)*cos(u))
}

internal const val VERT="""#version 300 es
layout(location=0) in vec3 pos;
layout(location=1) in vec3 normal;
layout(location=2) in vec2 tex;
uniform mat4 model;
uniform float yAxis;
uniform float material;
uniform vec3 joints[7];
out vec2 uv;
out vec3 n;
out vec3 local;

vec3 curve(vec3 a,vec3 b,vec3 c,vec3 d,float t) {
    float v=1.-t;
    return a*v*v*v+3.*b*v*v*t+3.*c*v*t*t+d*t*t*t;
}
vec3 axis(float t){
    if(material==8.){
        // Two links with a smooth bend around the elbow.
        vec3 a=mix(joints[0],joints[1],t*2.);
        vec3 b=mix(joints[1],joints[2],t*2.-1.);
        float f=clamp((t-.27)/.46,0.,1.);
        return mix(a,b,f*f*(3.-2.*f));
    }
    if(t<.5)return curve(joints[0],joints[1],joints[2],joints[3],t*2.);
    return curve(joints[3],joints[4],joints[5],joints[6],2.*t-1.);
}
void main() {
    uv=tex;
    vec3 point=pos;
    vec3 norm=normal;
    if(material==3. || material==8.) {
        float t=tex.y;
        vec3 tangent=normalize(axis(t+.003)-axis(t-.003));
        vec3 X=normalize(cross(vec3(0.,0.,1.),tangent));
        vec3 Y=cross(tangent,X);
        float a=tex.x*6.2831853;
        vec3 radial=X*cos(a)+Y*sin(a);
        float cap=material==3.?clamp((t-.924)/.076,0.,1.):0.;
        float r=material==3.?(.82-.578*t):(.315-.084*t);
        float taper=sqrt(max(0.,1.-cap*cap));
        norm=normalize(radial*taper+tangent*(cap+.082));
        point=axis(t)+r*taper*radial;
    }
    mat3 basis=mat3(model);
    vec3 inv=vec3(dot(basis[0],basis[0]),dot(basis[1],basis[1]),dot(basis[2],basis[2]));
    n=normalize(basis*(norm/inv));
    vec3 v=(model*vec4(point,1.)).xyz;
    local=point;
    gl_Position=vec4(v.x/1.87,yAxis*(1.45-v.y)/1.87,-v.z*.16,1.);
}
"""
internal const val FRAG="""#version 300 es
precision highp float;
in vec3 n;
in vec3 local;
in vec2 uv;
uniform sampler2D albedo;
uniform float flick;
uniform vec3 base;
uniform float material;
out vec4 outputColor;
void main() {
    vec3 N=normalize(n);
    vec3 paint=base;
    float ao=0.;
    if(material==1.){
        vec2 p=(uv-.5)*vec2(1476.5485,-534.07075);
        vec2 st=p/vec2(512.,384.)+.5;
        if(abs(p.x)<255. && abs(p.y)<191.)paint=mix(texture(albedo,st).rgb,p.y>90.?vec3(1.,.956,.72):base,smoothstep(244.,255.,abs(p.x)));
        else if(p.y>90.)paint=vec3(1.,.956,.72);
        else if(length((vec2(abs(p.x),p.y)-vec2(303.,-4.))/vec2(30.,24.))<1. ||
                length((vec2(abs(p.x),p.y)-vec2(434.,-56.))/vec2(33.,27.))<1. ||
                length((vec2(abs(p.x),p.y)-vec2(581.,12.))/vec2(26.,22.))<1.)paint=base*vec3(.41,.78,.7);
    }
    if(material==2.)ao=.85*smoothstep(.25,1.22,local.y);
    if(material==3.){
        float band=uv.y+.021*cos(uv.x*6.283+1.);
        float violet=max(1.-smoothstep(.003,.009,abs(band-.54)-.044),1.-smoothstep(.003,.009,abs(band-.736)-.05));
        violet=max(violet,smoothstep(.861,.873,band));
        // A pulse runs out along the rings, then retreats toward the body.
        float sweep=flick<.52?flick*2.42:(1.-flick)*2.62;
        float flash=(1.-smoothstep(.035,.205,abs(sweep-uv.y)))*step(.001,flick);
        vec3 bandColor=mix(vec3(.536,.308,1.),vec3(.12,1.,.89),flash);
        paint=mix(base,bandColor,violet);
        paint=mix(paint,vec3(1.,1.,.86),flash*flash*.7);
        ao=.78*(1.-smoothstep(.01,.44,uv.y));
    }
    if(material==4.)ao=.72*smoothstep(-.16,.48,local.y);
    if(material==7.)ao=.62*smoothstep(-.35,.56,local.y);
    if(material==8.)ao=.57*(1.-smoothstep(.1,.6,uv.y));
    if(material==9.) {
        paint=vec3(.085,.069,.19);
        float stripe=floor(local.y/.363+.5);
        float y=local.y-stripe*.363;
        float x=local.x-y*sign(abs(stripe)-.5);
        if(abs(y)<.128 && abs(x)<.5 && abs(stripe)<1.5 && local.z>0.)
            paint=stripe>.5?vec3(.08,1.,.75):stripe<-.5?vec3(.73,.39,1.):vec3(.32,.69,1.);
    }
    float d=dot(N,normalize(vec3(-.81,.62,.465)));
    float edge=1.-smoothstep(0.,.38,N.z);
    float shadow=1.-smoothstep(-.48,-.03,d);
    float diffuse=1.-smoothstep(-.35,.86,d);
    float cel=1.-smoothstep(-.172,-.123,d);
    vec3 shade=mix(vec3(.37,.735,1.17),vec3(.94,.53,.69),smoothstep(.02,.6,paint.r-paint.g));
    float sh=clamp(.54*diffuse+.13*shadow+.365*cel+ao,0.,1.2);
    if(material==1. && paint.b>.94){sh*=.51;shade=vec3(.69,.7,.99);}
    if(paint.r>.87 && paint.g>.77 && paint.b<.86)shade=vec3(1.,.806,.54);
    vec3 rgb=paint*mix(vec3(1.),shade,sh)+vec3(0.,0.,.033)*sh;
    rgb+=vec3(.097,.053,.106)*smoothstep(.68,1.,d)*smoothstep(.19,.56,paint.g);
    rgb+=vec3(.105,.082,.061)*edge*smoothstep(.16,.76,d);
    rgb+=vec3(.051,.034,.073)*edge*(1.-smoothstep(-.66,-.2,d));
    outputColor=vec4(material==9. || material==5.?paint:rgb,1.);
}
"""
