#version 330
#extension GL_ARB_separate_shader_objects : require
// FastTerrain: the farthest (red) and nearest (green) depth in each tile of the picture.
// Depth is reversed: 1 is right in front of the camera, 0 is the sky.

uniform sampler2D InSampler;

layout(location = 0) out vec4 range;

// The size of TerrainDepth's texture.
const ivec2 TILES = ivec2(320, 180);

void main() {
	ivec2 size = textureSize(InSampler, 0);
	ivec2 tile = ivec2(gl_FragCoord.xy);
	// Rounded outwards: a pixel on the border belongs to both tiles.
	ivec2 from = tile * size / TILES, to = min(((tile + 1) * size + TILES - 1) / TILES, size);
	float farthest = 1.0, nearest = 0.0;
	for (int y = from.y; y < to.y; y++) {
		for (int x = from.x; x < to.x; x++) {
			float depth = texelFetch(InSampler, ivec2(x, y), 0).r;
			farthest = min(farthest, depth);
			nearest = max(nearest, depth);
		}
	}
	range = vec4(farthest, nearest, 0.0, 1.0);
}
