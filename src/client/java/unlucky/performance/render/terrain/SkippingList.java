package unlucky.performance.render.terrain;

/** What a Sodium render list knows about its hidden sections. */
public interface SkippingList {
	/** The sections with something to draw, 256 bits by index in the region; Sodium's own array. */
	long[] unlucky$geometry();

	/** For each of the 256 sections the directions that aren't drawn at the moment, or null to draw all. See {@link SectionCells}. */
	byte[] unlucky$skipped();

	void unlucky$skip(byte[] directions);
}
