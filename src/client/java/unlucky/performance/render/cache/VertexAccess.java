package unlucky.performance.render.cache;

/** Whole vertices in and out of a {@code BufferBuilder}. */
public interface VertexAccess {
	int unlucky$count();

	int unlucky$vertexSize();

	/** Still open, with every element of the last vertex written. */
	boolean unlucky$complete();

	long unlucky$lastVertex();

	/** Copies finished vertices to the end and returns where they start. */
	long unlucky$append(long vertices, int count);
}
