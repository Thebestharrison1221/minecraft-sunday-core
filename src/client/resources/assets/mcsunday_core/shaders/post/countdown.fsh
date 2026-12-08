#version 330

// Countdown upgrade: the world starts grey and warped, colour pours in from the centre as the count
// reaches 1 while warp-speed streaks and a zoom blur build up, then GO fires a shockwave and fades out.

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

vec3 sampleSplit(vec2 uv, vec2 split) {
    return vec3(
        texture(InSampler, clamp(uv + split, 0.001, 0.999)).r,
        texture(InSampler, clamp(uv, 0.001, 0.999)).g,
        texture(InSampler, clamp(uv - split, 0.001, 0.999)).b);
}

void main() {
    float fade = 1.0 - clamp(Go, 0.0, 1.0);
    float p = Progress;
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
    vec2 c = (texCoord - 0.5) * aspect;
    float dist = length(c);
    vec2 dir = c / max(dist, 0.0001);

    // slow swirl plus outward ripples, tightening towards zero
    float warp = (0.006 + 0.03 * p * p) * fade;
    float angle = warp * 5.0 * sin(Time * 1.7 - dist * 8.0);
    vec2 w = mat2(cos(angle), -sin(angle), sin(angle), cos(angle)) * c;
    w += dir * sin(dist * 38.0 - Time * 7.0) * warp * 0.5;

    // GO: a ring of distortion racing outwards
    float wave = Go * 2.2;
    float band = Go > 0.0 ? exp(-pow((dist - wave) * 9.0, 2.0)) * (1.0 - Go) : 0.0;
    w += dir * band * 0.06;

    vec2 uv = w / aspect + 0.5;

    // zoom blur towards the centre that ramps up hard in the last seconds
    float zoom = 0.07 * p * p * p * fade;
    vec2 toCentre = vec2(0.5) - uv;
    vec2 split = (c / aspect) * (0.004 + 0.012 * p) * fade + dir / aspect * band * 0.01;
    vec3 col = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        col += sampleSplit(uv + toCentre * zoom * float(i) / 7.0, split);
    }
    col /= 8.0;

    // colour pours in from the centre; the edge wobbles like liquid
    float edge = p * 1.35 + (noise(c * 5.0 + Time * 0.7) - 0.5) * 0.2;
    float filled = smoothstep(edge, edge - 0.12, dist);
    float grey = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 outCol = mix(vec3(grey) * 0.8, col, max(filled, 1.0 - fade));

    // warm glow riding the edge of the colour
    float rim = smoothstep(0.07, 0.0, abs(dist - edge)) * fade * (1.0 - p * 0.4);
    outCol += rim * 0.18 * vec3(1.0, 0.75, 0.4);

    // warp-speed streaks rushing outwards, only near the end
    float ang = atan(c.y, c.x) / 6.28318 + 0.5;
    float lane = mod(floor(ang * 160.0), 160.0);
    float h = hash(vec2(lane, 3.0));
    float along = fract(dist * 1.2 - Time * (1.5 + 2.5 * h) + h * 11.0);
    float streak = step(0.78, h) * smoothstep(0.0, 0.04, along) * (1.0 - smoothstep(0.04, 0.45, along));
    outCol += vec3(1.0, 0.95, 0.85) * streak * p * p * smoothstep(0.2, 0.85, dist) * fade;

    // shockwave glow and a quick saturation kick after GO
    outCol += band * vec3(0.55, 1.0, 0.7) * 0.6;
    float kick = Go > 0.0 ? (1.0 - Go) * 0.35 : 0.0;
    outCol = mix(vec3(dot(outCol, vec3(0.299, 0.587, 0.114))), outCol, 1.0 + kick);

    // vignette
    outCol *= 1.0 - smoothstep(0.3, 1.15, dist) * 0.55 * fade;

    // white flash on GO
    float flash = Go > 0.0 ? 1.0 - smoothstep(0.0, 0.25, Go) : 0.0;
    outCol = mix(outCol, vec3(1.0), flash * 0.8);

    fragColor = vec4(outCol, 1.0);
}
