#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(location = 0) in vec2 texCoord;
layout(std140) uniform Objective {
    vec4 mode;
};
layout(location = 0) out vec4 fragColor;

// The circular reticle is a separate HUD sprite. This pass affects only the world.
void main() {
    vec2 texel = vec2(1.0) / vec2(textureSize(InSampler, 0));
    vec2 p = texCoord - 0.5;
    float r = dot(p,p);
    vec2 uv = clamp(0.5+p*(1.0+mode.y*r),vec2(0.0),vec2(1.0));
    vec3 scene = texture(InSampler,uv).rgb;
    float brightness = dot(scene,vec3(0.2126,0.7152,0.0722));
    vec3 color;
    if (mode.x < 0.5) {
        vec2 fringe = p * r * texel * mode.z;
        color = vec3(texture(InSampler,uv+fringe).r,scene.g,texture(InSampler,uv-fringe).b);
    } else if (mode.x < 3.5) {
        float signal = min(scene.r,scene.b) - 1.75*scene.g;
        float body = smoothstep(0.04,0.16,signal);
        float t = mix(.11 + .34*brightness, .85 + .15*brightness, body);
        if (mode.x < 1.5) color = vec3(t);
        else if (mode.x < 2.5) color = vec3(1.0-t);
        else {
            vec3 cold = mix(vec3(.02,.02,.12),vec3(.48,.04,.49),smoothstep(.08,.52,t));
            color = mix(cold,vec3(1.,.42,.025),smoothstep(.44,.8,t));
            color = mix(color,vec3(1.,.97,.72),smoothstep(.78,.94,t));
        }
    } else {
        float gain = pow(max(brightness,0.0),0.48);
        color = vec3(.10,.90,.32)*gain + vec3(.005,.08,.012);
    }
    fragColor = vec4(color*(1.0 - mode.w*smoothstep(.08,.32,r)),1.0);
}
