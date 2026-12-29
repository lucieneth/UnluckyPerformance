package unlucky.performance.util;

/** A block entity that remembers how bright its place was, see {@code NearbyLight}. */
public interface KnownLight {
	/** When the light was looked up; 0 means never. */
	long unlucky$lightRevision();

	int unlucky$light();

	void unlucky$keepLight(int light, long revision);
}
