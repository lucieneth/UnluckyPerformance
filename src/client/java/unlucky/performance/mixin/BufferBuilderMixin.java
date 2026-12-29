package unlucky.performance.mixin;

import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;

import unlucky.performance.render.cache.VertexAccess;
import unlucky.performance.render.parallel.CubeShape;
import unlucky.performance.render.parallel.CubeTarget;

/** GeometryCache: finished vertices are copied in and out in one piece. MultiThread: room is kept for later ones. */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderMixin implements VertexAccess, CubeTarget {
	@Shadow
	@Final
	private ByteBufferBuilder buffer;
	@Shadow
	private long vertexPointer;
	@Shadow
	private int vertices;
	@Shadow
	@Final
	private int vertexSize;
	@Shadow
	private int elementsToFill;
	@Shadow
	private boolean building;
	@Shadow
	@Final
	private boolean entityFormat;

	@Override
	public int unlucky$count() {
		return vertices;
	}

	@Override
	public int unlucky$vertexSize() {
		return vertexSize;
	}

	@Override
	public boolean unlucky$complete() {
		return building && elementsToFill == 0;
	}

	@Override
	public long unlucky$lastVertex() {
		return vertexPointer;
	}

	@Override
	public long unlucky$append(long from, int count) {
		long to = unlucky$reserve(count);
		MemoryUtil.memCopy(from, to, (long) count * vertexSize);
		return to;
	}

	@Override
	public ByteBufferBuilder unlucky$bytes() {
		return buffer;
	}

	@Override
	public boolean unlucky$takesEntities() {
		return entityFormat && vertexSize == CubeShape.VERTEX_SIZE && building && elementsToFill == 0;
	}

	@Override
	public int unlucky$written() {
		return vertices;
	}

	@Override
	public long unlucky$last() {
		return vertexPointer;
	}

	@Override
	public long unlucky$reserve(int count) {
		int length = count * vertexSize;
		long to = buffer.reserve(length);
		vertices += count;
		vertexPointer = to + length - vertexSize;
		elementsToFill = 0;
		return to;
	}
}
