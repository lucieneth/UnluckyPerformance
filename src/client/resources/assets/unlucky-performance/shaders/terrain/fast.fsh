#version 460 core
// FastTerrain: Sodium's terrain pixels, with the same picture for less work.
//
// - The smooth look of far blocks takes four texture reads and the sharp look of near ones a fifth.
//   Sodium always does all five and then mixes them, although only a thin ring needs both.
// - From the third mipmap on, the four reads land within a tenth of a texel of each other. One is enough.
// - Near blocks read the full size texture directly, without working out a mipmap again.
// - Terrain in front of the fog skips it, and only terrain that really fades in looks up the sky behind it.
//   Sodium looks it up for almost half the picture, because of rounding.
//
// Names of inputs and defines come from Sodium's vertex shader and SodiumTerrainPipelines.

#include <sodium:globals.glsl>

layout(location = 0) in vec4 v_Color;
layout(location = 1) in vec2 v_TexCoord;
layout(location = 2) in vec2 v_FragDistance;
layout(location = 3) in float v_fadeFactor;

uniform sampler2D u_BlockTex;
#ifdef IMPROVED_FOG
uniform sampler2D SkySampler;
#endif
#ifdef CLOUDS_IN_FOG
uniform sampler2D CloudsSampler;
uniform sampler2D CloudsDepthSampler;
#endif
#ifdef CHECK_WATER_MASK
uniform sampler2D WaterMaskSampler;
#endif

layout(location = 0) out vec4 fragColor;

const float ONE_READ_FROM = 2.0;
// Between three corners that are all 1.0, rounding often gives a little less. That is no fade.
const float FADED_IN = 0.999;

float ramp(float at, float from, float to) {
	return at <= from ? 0.0 : at >= to ? 1.0 : (at - from) / (to - from);
}

/** Texels with hard edges that are only as soft as one pixel of the screen. */
vec4 sharp(vec2 across, vec2 down, vec2 size) {
	vec2 at = v_TexCoord / u_TexelSize;
	vec2 middle = round(at) - 0.5;
	vec2 inside = clamp((at - middle - 0.5) * u_TexelSize / size + 0.5, 0.0, 1.0);
	vec2 uv = (middle + inside) * u_TexelSize;
	vec2 a = across / u_TexelSize, d = down / u_TexelSize;
	if (max(dot(a, a), dot(d, d)) <= 1.0) return textureLod(u_BlockTex, uv, 0.0);
	return textureGrad(u_BlockTex, uv, across, down);
}

vec4 smooth4(vec2 across, vec2 down, float texel) {
	// log2 of the middle between the short and the long side of the pixel, in texels
	float level = max(0.0, 0.25 * log2(dot(across, across) * dot(down, down)) - log2(texel));
	if (level >= ONE_READ_FROM) return textureLod(u_BlockTex, v_TexCoord, level);
	vec2 a = vec2(0.125, 0.375) * u_TexelSize, b = vec2(0.375, -0.125) * u_TexelSize;
	return 0.25 * (textureLod(u_BlockTex, v_TexCoord + a, level) + textureLod(u_BlockTex, v_TexCoord - a, level)
			+ textureLod(u_BlockTex, v_TexCoord + b, level) + textureLod(u_BlockTex, v_TexCoord - b, level));
}

vec4 blockColor() {
	vec2 across = dFdx(v_TexCoord), down = dFdy(v_TexCoord);
	vec2 size = sqrt(across * across + down * down);
	if (!u_UseRGSS) return sharp(across, down, size);
	float texel = min(u_TexelSize.x, u_TexelSize.y);
	float far = smoothstep(texel, texel * 2.0, max(size.x, size.y));
	if (far <= 0.0) return sharp(across, down, size);
	vec4 color = smooth4(across, down, texel);
	return far >= 1.0 ? color : mix(sharp(across, down, size), color, far);
}

vec3 behind() {
#ifdef IMPROVED_FOG
	ivec2 pixel = ivec2(gl_FragCoord.xy);
	vec3 sky = texelFetch(SkySampler, pixel, 0).rgb;
#ifdef CLOUDS_IN_FOG
	vec4 cloud = texelFetch(CloudsSampler, pixel, 0);
	if (cloud.a > 0.0 && texelFetch(CloudsDepthSampler, pixel, 0).r <= gl_FragCoord.z) sky = mix(sky, cloud.rgb / cloud.a, cloud.a);
#endif
	return sky;
#else
	return u_FogColor.rgb;
#endif
}

vec3 fogged(vec3 color) {
	float haze = ramp(v_FragDistance.y, u_EnvironmentFog.x, u_EnvironmentFog.y);
	float edge = ramp(v_FragDistance.x, u_RenderFog.x, u_RenderFog.y);
	float fog = max(haze, edge);
	float blend = max(smoothstep(0.9, 1.0, haze), edge);
	if (blend <= 0.0 && v_fadeFactor >= FADED_IN) return mix(color, u_FogColor.rgb, fog);
	vec3 back = behind();
	return mix(back, mix(color, mix(u_FogColor.rgb, back, blend), fog), v_fadeFactor);
}

void main() {
	vec4 color = blockColor() * v_Color;
#ifdef ALPHA_CUTOUT
	if (color.a < ALPHA_CUTOUT) discard;
#endif
#ifdef CHECK_WATER_MASK
	if (gl_FragCoord.z <= texelFetch(WaterMaskSampler, ivec2(gl_FragCoord.xy), 0).r) discard;
#endif
	if (v_FragDistance.y > u_EnvironmentFog.x || v_FragDistance.x > u_RenderFog.x || v_fadeFactor < FADED_IN) color.rgb = fogged(color.rgb);
	fragColor = color;
}
