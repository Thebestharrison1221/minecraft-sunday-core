#version 330

// Countdown upgrade: the world drains to black and white as the chunks drop away, and colour comes
// back as they fall into place. GO gives a gentle zoom that settles.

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

void main() {
    float fade = 1.0 - clamp(Go, 0.0, 1.0);
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);

    float punch = Go > 0.0 ? 1.0 - smoothstep(0.0, 0.5, Go) : 0.0;
    vec2 uv = 0.5 + (texCoord - 0.5) * (1.0 - 0.03 * punch);
    vec3 col = texture(InSampler, clamp(uv, 0.001, 0.999)).rgb;

    // drains to black and white at the start, colour returns as the chunks land
    float grey = dot(col, vec3(0.299, 0.587, 0.114));
    float drain = smoothstep(0.0, 0.8, Time) * (1.0 - smoothstep(0.18, 1.0, Progress));
    col = mix(col, vec3(grey), drain * fade);

    // soft vignette while counting
    float dist = length((texCoord - 0.5) * aspect);
    col *= 1.0 - smoothstep(0.45, 1.2, dist) * 0.3 * fade;

    fragColor = vec4(col, 1.0);
}
