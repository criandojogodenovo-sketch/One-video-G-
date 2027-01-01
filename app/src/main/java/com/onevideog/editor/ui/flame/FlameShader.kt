package com.onevideog.editor.ui.flame

/**
 * v0.12.0 (ronda de INTERFACE) — the attached flame GLSL fragment shader
 * (assets: "flame shader (2).txt"), VERBATIM, as the single source of the
 * hero-card flame.
 *
 * Porting contract (the prescription):
 *  - the exact shader code — noise/fbm field, body shape, 5-stop heat
 *    gradient, embers and edge fade — is NEVER replaced by a drawn
 *    animation;
 *  - AGSL (Android Graphics Shading Language, API 33+) renders it as a
 *    RuntimeShader on the hero card. AGSL is a GLSL dialect: the source
 *    needs the mechanical API adaptations of the dialect (half/float
 *    precision qualifiers, sk_FragCoord/sk_fragCoordSize uniforms,
 *    `sk_fragColor`, the AGSL main signature) — the MATH and every constant
 *    are untouched, line by line;
 *  - pre-33 devices (or without RuntimeShader support) get the STATIC
 *    fallback: the SAME shader evaluated ONCE at t=0 into a bitmap — not a
 *    drawn placeholder.
 *
 * This object holds the shader source + the pure helpers (the dialect
 * adaptation table, the supported() gate). JVM-testable
 * (FlameShaderSourceTest) without any Android class.
 */
object FlameShader {

    /** Suffix for the shader cache (see FlameFallback). */
    const val PREFS = "flame_shader"

    /**
     * The AGSL source — the attached GLSL, mechanically adapted (dialect
     * only, math untouched):
     *
     *  GLSL                          AGSL
     *  ----                          ----
     *  precision highp float       → (AGSL is highp float by default; the
     *                                qualifier line is dropped — half2/half
     *                                would change precision, so the port
     *                                keeps float2/float everywhere)
     *  uniform vec2 u_res          → uniform float2 u_res
     *  uniform float u_time        → uniform float u_time
     *  gl_FragCoord.xy / u_res     → float2(fragCoord.x, u_res.y-fragCoord.y)/u_res
     *                                — AGSL's coordinate origin is the
     *                                TOP-LEFT; GL's gl_FragCoord is
     *                                bottom-left. The y FLIP keeps the
     *                                shader's "uv.y grows where the flame
     *                                rises" math in the SAME orientation
     *                                (PR#34 fix: the animated flame drew
     *                                upside down; the CPU fallback already
     *                                flipped (h-1-j) — both match now).
     *  gl_FragColor                → the return value of main (float4 out;
     *                                the source writes vec4(col, al) — same
     *                                channels)
     *  vec2/vec3/vec4              → float2/float3/float4
     *  mix                         → mix (AGSL supports it)
     *  main()                      → main() — the AGSL fragment entry point
     *
     * Everything else — hash, noise, fbm (5 octaves), the p/w fields, the
     * width/body/d flame shape, the 4 colour mixes of the heat gradient,
     * the glow, the 14 embers loop, the edge fade, every constant (0.72,
     * 0.75, 2.03, 3.2, 14, …) — is the attached file verbatim.
     */
    const val AGSL_SOURCE = """
uniform float2 u_res; uniform float u_time;
float hash(float2 p){p=fract(p*float2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float noise(float2 p){float2 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);
 return mix(mix(hash(i),hash(i+float2(1,0)),f.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),f.x),f.y);}
float fbm(float2 p){float v=0.0,a=0.5;for(int i=0;i<5;i++){v+=a*noise(p);p=p*2.03+float2(1.7,9.2);a*=0.5;}return v;}
float4 main(float2 fragCoord){
 float2 uv=float2(fragCoord.x, u_res.y-fragCoord.y)/u_res; float t=u_time;
 float y=(uv.y-0.04)/0.92; float x=(uv.x-0.5)*2.0;
 float2 p=float2(x*1.7,y*2.1-t*1.9);
 float2 w=float2(fbm(p+float2(0.0,-t*0.6)),fbm(p+float2(5.2,1.3)-t*0.4))-0.5;
 float n=fbm(p*1.35+w*2.2);
 float h=clamp(y,0.0,1.0);
 x+=w.x*1.1*h+sin(t*2.3+y*4.0)*0.05*h;
 float width=0.72*pow(max(1.0-h,0.0),0.75)*sqrt(smoothstep(-0.02,0.2,y))+0.001;
 float body=1.0-abs(x)/width;
 float d=body+(n-0.5)*(0.7+2.6*h)-h*0.25;
 float flame=smoothstep(0.0,0.55,d)*smoothstep(-0.02,0.06,y)*(1.0-smoothstep(0.86,1.0,y));
 float heat=clamp(d*0.75+(1.0-h)*0.5-0.22,0.0,1.0)*flame;
 float3 c=mix(float3(0.35,0.02,0.0),float3(0.95,0.23,0.07),smoothstep(0.02,0.3,heat));
 c=mix(c,float3(1.0,0.55,0.08),smoothstep(0.3,0.58,heat));
 c=mix(c,float3(1.0,0.83,0.35),smoothstep(0.58,0.82,heat));
 c=mix(c,float3(1.0,0.97,0.86),smoothstep(0.82,1.0,heat));
 float a=flame;
 float fl=0.85+0.15*noise(float2(t*7.0,0.0));
 float glow=exp(-3.2*length(float2((uv.x-0.5)*1.5,uv.y-0.28)))*0.55*fl;
 float3 col=c*a+float3(0.95,0.23,0.07)*glow*(1.0-a);
 float al=clamp(a+glow*(1.0-a),0.0,1.0);
 for(int i=0;i<14;i++){float fi=float(i);float life=fract(t*(0.28+0.2*hash(float2(fi,1.0)))+hash(float2(fi,2.0)));
  float2 e=float2(0.5+(hash(float2(fi,3.0))-0.5)*0.45+sin(t*2.0+fi)*0.06*life,0.22+life*0.76);
  float s=smoothstep(0.012*(1.0-life)+0.002,0.0,length((uv-e)*float2(1.0,u_res.y/u_res.x)))*(1.0-life);
  col+=float3(1.0,0.6,0.2)*s;al=max(al,s);}
 float edge=smoothstep(0.0,0.28,uv.x)*smoothstep(1.0,0.72,uv.x)*smoothstep(1.0,0.7,uv.y);
 return float4(col,al)*edge;
}
"""

    /**
     * The RAW GLSL (the attached file, verbatim) — kept as the reference and
     * used by the GLES path documentation; also what the source test pins.
     */
    const val GLSL_REFERENCE = """
precision highp float;
uniform vec2 u_res; uniform float u_time;
float hash(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float noise(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);
 return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);}
float fbm(vec2 p){float v=0.0,a=0.5;for(int i=0;i<5;i++){v+=a*noise(p);p=p*2.03+vec2(1.7,9.2);a*=0.5;}return v;}
void main(){
 vec2 uv=gl_FragCoord.xy/u_res; float t=u_time;
 float y=(uv.y-0.04)/0.92; float x=(uv.x-0.5)*2.0;
 vec2 p=vec2(x*1.7,y*2.1-t*1.9);
 vec2 w=vec2(fbm(p+vec2(0.0,-t*0.6)),fbm(p+vec2(5.2,1.3)-t*0.4))-0.5;
 float n=fbm(p*1.35+w*2.2);
 float h=clamp(y,0.0,1.0);
 x+=w.x*1.1*h+sin(t*2.3+y*4.0)*0.05*h;
 float width=0.72*pow(max(1.0-h,0.0),0.75)*sqrt(smoothstep(-0.02,0.2,y))+0.001;
 float body=1.0-abs(x)/width;
 float d=body+(n-0.5)*(0.7+2.6*h)-h*0.25;
 float flame=smoothstep(0.0,0.55,d)*smoothstep(-0.02,0.06,y)*(1.0-smoothstep(0.86,1.0,y));
 float heat=clamp(d*0.75+(1.0-h)*0.5-0.22,0.0,1.0)*flame;
 vec3 c=mix(vec3(0.35,0.02,0.0),vec3(0.95,0.23,0.07),smoothstep(0.02,0.3,heat));
 c=mix(c,vec3(1.0,0.55,0.08),smoothstep(0.3,0.58,heat));
 c=mix(c,vec3(1.0,0.83,0.35),smoothstep(0.58,0.82,heat));
 c=mix(c,vec3(1.0,0.97,0.86),smoothstep(0.82,1.0,heat));
 float a=flame;
 float fl=0.85+0.15*noise(vec2(t*7.0,0.0));
 float glow=exp(-3.2*length(vec2((uv.x-0.5)*1.5,uv.y-0.28)))*0.55*fl;
 vec3 col=c*a+vec3(0.95,0.23,0.07)*glow*(1.0-a);
 float al=clamp(a+glow*(1.0-a),0.0,1.0);
 for(int i=0;i<14;i++){float fi=float(i);float life=fract(t*(0.28+0.2*hash(vec2(fi,1.0)))+hash(vec2(fi,2.0)));
  vec2 e=vec2(0.5+(hash(vec2(fi,3.0))-0.5)*0.45+sin(t*2.0+fi)*0.06*life,0.22+life*0.76);
  float s=smoothstep(0.012*(1.0-life)+0.002,0.0,length((uv-e)*vec2(1.0,u_res.y/u_res.x)))*(1.0-life);
  col+=vec3(1.0,0.6,0.2)*s;al=max(al,s);}
 float edge=smoothstep(0.0,0.28,uv.x)*smoothstep(1.0,0.72,uv.x)*smoothstep(1.0,0.7,uv.y);
 gl_FragColor=vec4(col,al)*edge;
}
"""

    /** True when the device can run the shader live (API 33+ / RuntimeShader). */
    fun supported(sdkInt: Int): Boolean = sdkInt >= 33
}
