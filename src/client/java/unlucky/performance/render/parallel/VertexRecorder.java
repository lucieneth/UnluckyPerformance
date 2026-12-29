package unlucky.performance.render.parallel;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Takes the vertices of one slice of a feature group in place of the game's shared
 * buffer, and hands them over in order afterwards.
 *
 * <p>The buffers are reused without waiting for the upload: a {@link ByteBufferBuilder}
 * keeps finished meshes until each one is closed, which the game does once it has
 * copied them to the GPU.
 */
public final class VertexRecorder {
	private static final int INITIAL_CAPACITY = 1 << 16;

	private final List<ByteBufferBuilder> buffers = new ArrayList<>();
	private final List<Segment> segments = new ArrayList<>();
	private final Map<RenderType, Segment> byType = new IdentityHashMap<>();
	private boolean canReorder;
	/** The segment that shares buffer 0 with others, so it has to be finished before the next one. */
	private Segment open;

	void begin(boolean canReorder) {
		this.canReorder = canReorder;
		segments.clear();
		byType.clear();
		open = null;
	}

	/** The same choices {@code RenderTypeFeatureRenderer.Group} makes, minus everything that needs the render thread. */
	public VertexConsumer getVertexBuilder(RenderType type) {
		boolean consolidate = type.canConsolidateConsecutiveGeometry();
		if (canReorder && consolidate) {
			Segment segment = byType.get(type);
			if (segment == null) {
				segment = new Segment(type, buffer(byType.size() + 1));
				byType.put(type, segment);
				segments.add(segment);
			}
			return segment.builder;
		}
		if (open == null || open.type != type || !consolidate) {
			if (open != null) open.finish();
			open = new Segment(type, buffer(0));
			segments.add(open);
		}
		return open.builder;
	}

	void end() {
		for (Segment segment : segments) segment.finish();
	}

	void mergeInto(GroupAccess group, StagedVertexBuffer target) {
		for (Segment segment : segments) {
			if (segment.mesh == null) continue;
			((StagedBufferAccess) target).unlucky$append(group.unlucky$draw(segment.type), segment.mesh);
		}
		segments.clear();
		byType.clear();
		open = null;
	}

	/**
	 * After a failure. The buffers are dropped rather than closed: they may still hold
	 * meshes of an earlier group that the game has yet to upload this frame.
	 */
	void discard() {
		segments.clear();
		byType.clear();
		open = null;
		buffers.clear();
	}

	private ByteBufferBuilder buffer(int index) {
		while (buffers.size() <= index) buffers.add(new ByteBufferBuilder(INITIAL_CAPACITY));
		return buffers.get(index);
	}

	private static final class Segment {
		final RenderType type;
		final BufferBuilder builder;
		MeshData mesh;
		private boolean finished;

		Segment(RenderType type, ByteBufferBuilder buffer) {
			this.type = type;
			this.builder = new BufferBuilder(buffer, type.primitiveTopology(), type.format());
		}

		void finish() {
			if (finished) return;
			finished = true;
			mesh = builder.build();
		}
	}
}
