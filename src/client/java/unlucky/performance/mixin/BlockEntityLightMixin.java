package unlucky.performance.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import unlucky.performance.util.KnownLight;

@Mixin(BlockEntity.class)
public abstract class BlockEntityLightMixin implements KnownLight {
	@Unique private long unlucky$lightRevision;
	@Unique private int unlucky$light;

	@Override
	public long unlucky$lightRevision() {
		return unlucky$lightRevision;
	}

	@Override
	public int unlucky$light() {
		return unlucky$light;
	}

	@Override
	public void unlucky$keepLight(int light, long revision) {
		unlucky$light = light;
		unlucky$lightRevision = revision;
	}
}
