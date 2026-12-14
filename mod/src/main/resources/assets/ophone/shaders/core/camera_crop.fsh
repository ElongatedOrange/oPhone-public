#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const float TARGET_ASPECT = 9.0 / 16.0;

void main() {
    vec2 size = vec2(textureSize(InSampler, 0));
    float aspect = size.x / size.y;
    vec2 scale = aspect > TARGET_ASPECT ? vec2(TARGET_ASPECT / aspect, 1.0) : vec2(1.0, aspect / TARGET_ASPECT);
    vec2 uv = vec2(0.5) + (texCoord - vec2(0.5)) * scale;
    fragColor = vec4(texture(InSampler, uv).rgb, 1.0);
}
