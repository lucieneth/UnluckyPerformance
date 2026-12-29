package unlucky.performance.render.parallel;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;

/** On {@code BufferBuilder}: room for vertices that are written later. */
public interface CubeTarget {
	ByteBufferBuilder unlucky$bytes();

	/** Whether it takes whole entity vertices and the last one is finished. */
	boolean unlucky$takesEntities();

	int unlucky$written();

	/** The last vertex. */
	long unlucky$last();

	/** Counts the vertices as written and returns where the first one belongs. */
	long unlucky$reserve(int count);

	/** On {@link ByteBufferBuilder}. */
	interface Bytes {
		/** Moves when the buffer grows. */
		long unlucky$start();
	}
}
