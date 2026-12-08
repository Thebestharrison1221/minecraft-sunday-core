#version 330

// Countdown upgrade: the world starts grey and warped, colour pours in from the centre as the
// count reaches 1, and GO flashes white and fades the effect out.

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

    // warp: a slow swirl plus outward ripples, stronger near the end
    float warp = (0.006 + 0.03 * Progress * Progress) * fade;
    float angle = warp * 5.0 * sin(Time * 1.7 - dist * 8.0);
    vec2 swirled = mat2(cos(angle), -sin(angle), sin(angle), cos(angle)) * c;
    vec2 ripple = (c / max(dist, 0.0001)) * sin(dist * 38.0 - Time * 7.0) * warp * 0.5;
    vec2 uv = clamp(swirled / aspect + 0.5 + ripple, 0.001, 0.999);

    // chromatic split that grows towards zero
    vec2 split = (c / aspect) * (0.004 + 0.012 * Progress) * fade;
    vec3 col = vec3(
        texture(InSampler, clamp(uv + split, 0.001, 0.999)).r,
        texture(InSampler, uv).g,
        texture(InSampler, clamp(uv - split, 0.001, 0.999)).b);

    // colour pours in from the centre; the edge wobbles like liquid
    float edge = Progress * 1.35 + (noise(c * 5.0 + Time * 0.7) - 0.5) * 0.2;
    float filled = smoothstep(edge, edge - 0.12, dist);
    float grey = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 outCol = mix(vec3(grey) * 0.8, col, max(filled, 1.0 - fade));

    // warm glow riding the edge of the colour
    float rim = smoothstep(0.07, 0.0, abs(dist - edge)) * fade * (1.0 - Progress * 0.4);
    outCol += rim * 0.18 * vec3(1.0, 0.75, 0.4);

    // vignette
    float vig = smoothstep(0.3, 1.15, dist) * 0.55 * fade;
    outCol *= 1.0 - vig;

    // white flash on GO
    float flash = Go > 0.0 ? 1.0 - smoothstep(0.0, 0.35, Go) : 0.0;
    outCol = mix(outCol, vec3(1.0), flash * 0.85);

    fragColor = vec4(outCol, 1.0);
}
