package unlucky.performance.mixinplugin;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Leaves the game alone next to UnluckyClient, and Sodium's classes where there is no Sodium. */
public final class MixinSwitch implements IMixinConfigPlugin {
	private final boolean active = !FabricLoader.getInstance().isModLoaded("unlucky");
	private final boolean sodium = FabricLoader.getInstance().isModLoaded("sodium");

	@Override
	public boolean shouldApplyMixin(String target, String mixin) {
		return active && (sodium || !mixin.contains(".mixin.Sodium"));
	}

	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> mine, Set<String> others) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {
	}

	@Override
	public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
	}
}
