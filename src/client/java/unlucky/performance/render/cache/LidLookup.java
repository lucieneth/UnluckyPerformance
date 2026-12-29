package unlucky.performance.render.cache;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A chest or shulker box that knows whether its lid is moving. Read from the section workers. */
public interface LidLookup {
	/** True from the moment the lid starts to open until it is fully closed again. */
	boolean unlucky$moving();

	/** The lid state of one block entity. Written on the client thread only. */
	final class Lid {
		private volatile boolean moving;
		/** The moving other half of a double chest, which moves this half as well. */
		private volatile BlockEntity partner;
		private boolean open;

		public boolean moving() {
			return moving || partner != null;
		}

		/** The server said how many players look inside. */
		public void event(BlockPos pos, boolean open) {
			this.open = open;
			if (open && !moving) {
				moving = true;
				TerrainChests.changed(pos);
			}
		}

		/** After the animation of this tick. */
		public void tick(BlockPos pos, boolean closed) {
			if (moving && !open && closed) {
				moving = false;
				TerrainChests.changed(pos);
			}
			BlockEntity other = partner;
			if (other != null && (other.isRemoved() || !(other instanceof ChestLookup half) || !half.unlucky$lid().moving)) {
				partner = null;
				TerrainChests.changed(pos);
			}
		}

		/** Only while this half moves: tells the other half. */
		public void movePartner(BlockEntity self, BlockEntity other) {
			if (!moving || !(other instanceof ChestLookup half)) return;
			Lid lid = half.unlucky$lid();
			if (lid.partner == self) return;
			lid.partner = self;
			TerrainChests.changed(other.getBlockPos());
		}

		public boolean movingItself() {
			return moving;
		}
	}
}
