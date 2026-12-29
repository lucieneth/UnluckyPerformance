package unlucky.performance.render.cache;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** What {@link FrameLookup} remembers about one item frame. Kept on the frame itself, so it goes away with it. */
public final class StillFrame {
	/** The frame gets a new box whenever it moves, turns or takes a map, so the same box means the same place. */
	AABB box;
	/** The box the game tests against the view: half a block larger. */
	AABB tested;
	FrameLookup.Section section;
	FrameLookup.Sight sight;

	ItemStack item;
	boolean map;

	EntityRenderState state;
	ItemStack stateItem;
	AABB stateBox;
	int stateRotation, stateModels;
	long statePeriod;

	/** Added to every item frame by a mixin. */
	public interface Holder {
		StillFrame unlucky$still();
	}
}
