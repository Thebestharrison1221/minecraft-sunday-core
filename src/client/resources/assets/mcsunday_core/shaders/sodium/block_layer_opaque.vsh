#version 330 core

// Sodium's chunk vertex shader with one addition: during the countdown every chunk section drops away,
// then they fall back into place, nearest first, the last ones landing on zero. The countdown arrives in
// u_FadePeriodInv as a negative encoded value; otherwise this behaves exactly like Sodium's own shader.

#moj_import <sodium:globals.glsl>
#moj_import <sodium:fog.glsl>
#moj_import <sodium:chunk_vertex.glsl>

out vec4 v_Color;
out vec2 v_TexCoord;

#ifdef USE_FOG
out vec2 v_FragDistance;
out float fadeFactor;
#endif

uniform isamplerBuffer u_SectionTimeInfo;

#ifdef VULKAN
layout(push_constant) uniform PC {
    vec3 u_RegionOffset;
    int u_CurrentTime;
    uint u_RegionID;
};
#else
uniform vec3 u_RegionOffset;
uniform int u_CurrentTime;
uniform uint u_RegionID;
#endif

uniform sampler2D u_LightTex; // The light map texture sampler

uvec3 _get_relative_chunk_coord(uint pos) {
    // Packing scheme is defined by LocalSectionIndex
    return uvec3(pos) >> uvec3(5u, 0u, 2u) & uvec3(7u, 3u, 7u);
}

vec3 _get_draw_translation(uint pos) {
    return _get_relative_chunk_coord(pos) * vec3(16.0);
}

float _fall_hash(float n) {
    return fract(sin(n * 12.9898) * 43758.5453);
}

void main() {
    _vert_init();

    // Transform the chunk-local vertex position into world model space
    vec3 translation = u_RegionOffset + _get_draw_translation(_draw_id);
    vec3 position = _vert_position + translation;

    // countdown: decode progress and drop-away, then work out where this section is
    // (keep in step with CountdownClient's falling section)
    bool falling = u_FadePeriodInv < 0.0;
    float shown = 1.0;
    if (falling) {
        float e = -u_FadePeriodInv - 1.0;
        float progress = floor(e / 1024.0) / 1023.0;
        float awayTime = mod(e, 1024.0) / 1023.0;
        float h = _fall_hash(float(u_RegionID * 256u + _draw_id));
        float radius = max(32.0, u_RenderFog.y);
        float dist = length(translation.xz + 8.0); // camera-relative, so this is distance from the player
        float order = min(1.0, dist / radius) * 0.85 + h * 0.15;
        float lp = clamp((progress - 0.18 - order * 0.52) / 0.3, 0.0, 1.0);
        float y;
        if (lp <= 0.0) {
            float a = clamp(awayTime * 1.4 - h * 0.4, 0.0, 1.0);
            y = a >= 1.0 ? -4096.0 : -80.0 * a * a; // eases into a drop, then is parked out of sight
            shown = 1.0 - a * a * (3.0 - 2.0 * a);
        } else {
            float u = 1.0 - lp;
            y = 90.0 * u * u * u; // comes down from high above and eases gently into place
            float s = clamp(lp / 0.4, 0.0, 1.0);
            shown = s * s * (3.0 - 2.0 * s);
        }
        position.y += y;
    }

#ifdef USE_FOG
    v_FragDistance = getFragDistance(position);

    int chunkId = int(_draw_id);
    int chunkFade = texelFetch(u_SectionTimeInfo, int((u_RegionID * 256u) + uint(chunkId))).r;
    float fade = falling ? 1.0 : clamp(float(u_CurrentTime - chunkFade) * u_FadePeriodInv, 0.0, 1.0);
    fadeFactor = ((chunkFade < 0) ? 1.0 : fade) * shown;
#endif

    // Transform the vertex position into model-view-projection space
    gl_Position = u_ProjectionMatrix * u_ModelViewMatrix * vec4(position, 1.0);

    // Add the light color to the vertex color, and pass the texture coordinates to the fragment shader
    v_Color = _vert_color * texture(u_LightTex, _vert_tex_light_coord);
    v_TexCoord = (_vert_tex_diffuse_coord_bias * u_TexCoordShrink) + _vert_tex_diffuse_coord; // FMA for precision
}
