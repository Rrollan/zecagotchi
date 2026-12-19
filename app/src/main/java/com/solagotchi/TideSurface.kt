package com.solagotchi

internal const val TOY_V="""#version 300 es
precision highp float;
layout(location=0) in vec3 pos;
layout(location=1) in vec3 normal;
layout(location=2) in mat4 local;
layout(location=6) in vec4 tint;
uniform mat4 camera;
out vec3 n;
out vec2 uv;
flat out vec4 color;
void main(){
    mat3 m=mat3(local);
    vec3 inv=1./max(vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2])),vec3(0.000001));
    n=normalize(m*(normal*inv));
    color=tint;uv=pos.xy;
    gl_Position=camera*local*vec4(pos,1.);
}"""
internal const val TOY_F="""#version 300 es
precision mediump float;
in vec3 n;
in vec2 uv;
flat in vec4 color;
out vec4 o;
void main(){
    float f=color.a;
    if(f<0.){
        float a=-f*pow(max(0.,1.-dot(uv,uv)),2.);
        o=vec4(color.rgb*a,a);return;
    }
    vec3 N=normalize(n);
    vec3 base=color.rgb;
    float diffuse=dot(N,vec3(-.48,.76,.43));
    float wrap=smoothstep(-.64,1.,diffuse);
    float edge=pow(1.-abs(N.z),2.);
    vec3 tone=mix(vec3(.69,.61,.81),vec3(1.10,1.08,.99),wrap);
    vec3 rgb=base*tone+vec3(.07,.025,.003)*max(0.,-N.y);
    rgb+=edge*(.09+.44*max(N.y,0.))*vec3(1.,.91,.71)*smoothstep(0.,.5,max(base.r,max(base.g,base.b)));
    float spec=max(dot(N,vec3(-.31,.54,.782)),0.);
    rgb+=vec3(1.,.95,.84)*(.115*pow(spec,10.)+min(f,1.)*.54*pow(spec,38.));
    if(f>=2.)rgb=base;
    o=vec4(rgb,1.);
}"""
internal const val SKY_V="""#version 300 es
out vec2 v;
void main(){
    v=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
    gl_Position=vec4(v*2.-1.,.99,1.);
}"""
internal const val SKY_F="""#version 300 es
precision highp float;
in vec2 v;
uniform vec4 scene;
out vec4 o;
void main(){
    float t=scene.y;
    float x=v.x;
    float y=1.-v.y;
    vec2 p=vec2(x,y*scene.w*.2);
    vec3 col;
    if(scene.x>2.5){
        float w=sin(p.x*9.+p.y*6.+t*.52)*.015+sin(36.*p.x-7.*p.y+t)*.004;
        col=mix(vec3(.075,.68,.93),vec3(.21,.902,.884),smoothstep(.02,.93,y+w));
        if(scene.z>3.5)col=mix(vec3(.26,.51,.88),vec3(.44,.88,1.),y+w);
        else if(scene.z>2.5)col=mix(vec3(.22,.17,.54),vec3(.20,.68,.86),y+w);
        else col=mix(col,mix(vec3(.035,.65,.87),vec3(.08,.92,.78),y+w),smoothstep(0.,2.,scene.z));
        col+=vec3(.10,.065,.02)*sin(11.*p.x-2.*p.y+.32*sin(t*.57));
        float f=abs(fract((p.y+w)*12.+t*.037)-.5);
        float l=sin(p.x*51.+floor(p.y*12.)*17.+t*.42);
        col+=vec3(.29,.19,.16)*(1.-smoothstep(.005,.045,f))*smoothstep(.905,.999,l);
        col=mix(vec3(.35686,.78824,.92941),col,smoothstep(0.,.105,y));
        col=mix(col,vec3(.29,.81,.914),smoothstep(.915,1.,y));
    }else if(scene.x<.5){
        // Open water under the playable sandbar. Ripples follow the surface, not the camera.
        float z=.5+.5*sin(p.x*11.+3.7*p.y+.44*t+sin(6.*p.y-.72*t));
        float basin=smoothstep(0.,.85,y+.08*z);
        col=mix(vec3(.055,.55,.91),vec3(.008,.86,.84),basin);
        col+=vec3(.11,.105,.046)*z;
        float r=length((p-vec2(.5,.54*scene.w*.2))*vec2(1.,1.86));
        float wave=sin(35.*p.y+4.*p.x+t*.63)*.005+sin(48.*p.x-12.*p.y+t)*.004;
        col+=vec3(.21,.12,.045)*(1.-smoothstep(.47,.58,r+wave));
        float line=abs(fract((p.y+wave)*18.-t*.064)-.5);
        float crest=sin(p.x*47.+floor((p.y+wave)*18.-t*.064)*19.+sin(p.y*21.)+t*.57);
        col+=vec3(.47,.33,.21)*(1.-smoothstep(.006,.066,line))*smoothstep(.78,.98,crest);
        col+=vec3(.052,.03,.012)*pow(.5+.5*sin(r*87.-2.4*t+wave*240.),8.)*smoothstep(.37,.53,r);
    }else if(scene.x<1.5){
        float d=length((p-vec2(.50,.50*scene.w*.2))*vec2(1.,.68));
        col=mix(vec3(.31,.19,.68),vec3(.055,.048,.247),smoothstep(.0,.67,d));
        col+=vec3(.01,.49,.75)*exp(-18.*abs(y-.565));
        if(y>.568)col+=vec3(.086,.122,.25)*(.5+.5*sin(220.*y+.84*sin(16.*x+3.*t)))*exp(-16.*(y-.568));
        col+=vec3(.012,.047,.076)*pow(abs(sin(x*15.+y*7.+.4*sin(t*.53))),8.);
    }else{
        col=mix(vec3(.22,.29,.84),vec3(1.,.548,.51),smoothstep(.02,.59,y));
        float d=length(p-vec2(.66,.46*scene.w*.2));
        col+=vec3(.67,.44,.15)*exp(-d*5.);
        col=mix(col,vec3(1.,.954,.675),1.-smoothstep(.164,.167,d));
        col=mix(col,vec3(.93,.42,.59),smoothstep(.6,.94,y));
    }
    o=vec4(col,1.);
}"""
