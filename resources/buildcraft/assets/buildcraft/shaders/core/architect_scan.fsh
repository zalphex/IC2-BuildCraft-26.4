#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord;
layout(location = 1) in float opacity;
layout(location = 2) in vec3 inverseEntry;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

void main() {
    vec4 color = texture(Sampler0, fract(texCoord));
    color.a *= opacity;
    if (color.a <= 0.0) discard;

    // Along a camera ray, crossing the last of the three near planes enters the box.
    // Use this projected depth for occlusion, so interior walls do not clip the grid.
    float invT = max(1.0, min(min(inverseEntry.x, inverseEntry.y), inverseEntry.z));
    float depth = ProjMat[3][2] * gl_FragCoord.w * invT - ProjMat[2][2];
    #ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    depth = depth * 0.5 + 0.5;
    #endif
    depth = clamp(depth, 0.0, 1.0);
    gl_FragDepth = depth;

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(depth, color.a);
    #elif defined(OIT_ACCUMULATE)
    fragColor = sampleColorForAccumulation(color, depth);
    #else
    fragColor = color;
    #endif
}
