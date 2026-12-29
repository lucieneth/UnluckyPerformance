package unlucky.performance.mixin;

import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import unlucky.performance.render.cache.StillFrame;

/** GeometryCache: a place on the frame for what is remembered about it. */
@Mixin(ItemFrame.class)
public class ItemFrameMixin implements StillFrame.Holder {
	@Unique private StillFrame unlucky$still;

	@Override
	public StillFrame unlucky$still() {
		if (unlucky$still == null) unlucky$still = new StillFrame();
		return unlucky$still;
	}
}
