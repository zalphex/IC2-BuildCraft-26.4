#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec2 UV3;
layout(location = 6) in vec3 Normal;

layout(location = 0) out vec2 texCoord;
layout(location = 1) out float opacity;
layout(location = 2) out vec3 inverseEntry;

float decodeRatio(ivec2 bits) {
    return uintBitsToFloat((uint(bits.x) & 65535u) | (uint(bits.y) << 16u));
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord = UV0;
    opacity = Color.a;
    inverseEntry = vec3(decodeRatio(UV1), decodeRatio(UV2), UV3.x);
}
