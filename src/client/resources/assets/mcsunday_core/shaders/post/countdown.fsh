#version 330

// Countdown upgrade: the world starts grey with a gentle wave and film grain, colour pours back in
// from the centre as the count reaches zero, and GO punches the view in with a brief colour split.

uniform sampler2D InSampler;

in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform CountdownConfig {
    float Progress; // 0 at the start of the countdown, 1 at zero
    float Time;     // seconds, for animation
    float Go;       // 0 while counting, 0..1 over the fade-out after GO
};

out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

void main() {
    float fade = 1.0 - clamp(Go, 0.0, 1.0);
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
    vec2 c = (texCoord - 0.5) * aspect;
    float dist = length(c);

    // GO: a quick zoom punch that settles back
    float punch = Go > 0.0 ? 1.0 - smoothstep(0.0, 0.35, Go) : 0.0;
    vec2 uv = 0.5 + (texCoord - 0.5) * (1.0 - 0.06 * punch);

    // gentle wave
    float amount = (0.002 + 0.004 * Progress) * fade;
    uv += vec2(sin(texCoord.y * 12.0 + Time * 1.5), cos(texCoord.x * 10.0 + Time * 1.2)) * amount;

    // brief colour split during the punch
    vec2 split = (texCoord - 0.5) * 0.02 * punch;
    vec3 col = vec3(
        texture(InSampler, clamp(uv + split, 0.001, 0.999)).r,
        texture(InSampler, clamp(uv, 0.001, 0.999)).g,
        texture(InSampler, clamp(uv - split, 0.001, 0.999)).b);

    // colour pours in from the centre
    float edge = Progress * 1.3 + (noise(c * 4.0 + Time * 0.5) - 0.5) * 0.12;
    float filled = smoothstep(edge, edge - 0.15, dist);
    float grey = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 outCol = mix(vec3(grey), col, max(filled, 1.0 - fade));

    // soft vignette and film grain while counting
    outCol *= 1.0 - smoothstep(0.4, 1.2, dist) * 0.35 * fade;
    outCol += (hash(texCoord * OutSize + fract(Time * 7.0) * 100.0) - 0.5) * 0.05 * fade;

    fragColor = vec4(outCol, 1.0);
}
