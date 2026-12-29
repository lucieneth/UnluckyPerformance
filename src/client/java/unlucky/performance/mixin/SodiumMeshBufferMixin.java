package unlucky.performance.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.terrain.SectionCells;

/** FastTerrain: notes where in the section the quads are. */
@Mixin(value = ChunkMeshBufferBuilder.class, remap = false)
abstract class SodiumMeshBufferMixin implements SectionCells.Notes {
	@Unique
	private int unlucky$facing;
	@Unique
	private long unlucky$filled;
	@Unique
	private float unlucky$sticksOut;

	@Override
	public void unlucky$facing(int direction) {
		unlucky$facing = direction;
	}

	@Override
	public long unlucky$filled() {
		return unlucky$filled;
	}

	@Override
	public float unlucky$sticksOut() {
		return unlucky$sticksOut;
	}

	@Inject(method = "start", at = @At("HEAD"))
	private void unlucky$forget(int sectionIndex, CallbackInfo ci) {
		unlucky$filled = 0;
		unlucky$sticksOut = 0;
	}

	@Inject(method = "push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V", at = @At("HEAD"))
	private void unlucky$note(ChunkVertexEncoder.Vertex[] quad, int materialBits, CallbackInfo ci) {
		float minX = quad[0].x, minY = quad[0].y, minZ = quad[0].z, maxX = minX, maxY = minY, maxZ = minZ;
		for (int i = 1; i < quad.length; i++) {
			ChunkVertexEncoder.Vertex vertex = quad[i];
			minX = Math.min(minX, vertex.x);
			maxX = Math.max(maxX, vertex.x);
			minY = Math.min(minY, vertex.y);
			maxY = Math.max(maxY, vertex.y);
			minZ = Math.min(minZ, vertex.z);
			maxZ = Math.max(maxZ, vertex.z);
		}
		unlucky$filled |= SectionCells.cells(minX, minY, minZ, maxX, maxY, maxZ, unlucky$facing);
		float low = -Math.min(minX, Math.min(minY, minZ)), high = Math.max(maxX, Math.max(maxY, maxZ)) - 16;
		unlucky$sticksOut = Math.max(unlucky$sticksOut, Math.max(low, high));
	}
}
