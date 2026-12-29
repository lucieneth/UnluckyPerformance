package unlucky.performance.feature;

import net.minecraft.world.entity.decoration.ItemFrame;
import unlucky.performance.settings.Amount;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Toggle;

/**
 * Stops distant item frames from being drawn.
 *
 * <p>An item frame is an <i>entity</i>, not a block entity: nothing about it is
 * baked into the chunk mesh, so every frame in view is re-extracted and
 * re-submitted every single rendered frame — its block model, the item model
 * inside it, and for map frames an entire map render. Vanilla culls them only by
 * frustum, so a storage room whose walls are papered in labelled frames pays that
 * cost for all of them at once, and the FPS loss scales linearly with how many
 * you built. Capping the distance is the whole fix: the ones across the room are
 * unreadable anyway.
 *
 * <p>Maps get their own (shorter) cap because they're the expensive kind — a map
 * frame re-renders its texture where an item frame just draws a model.
 *
 * <p>The fade happens inside the cap, so it never draws a frame that would have been skipped.
 */
public class ItemFrames extends Feature {
	public final Amount distance = add(new Amount("Distance",
			"Item frames further away than this aren't drawn", 24, 4, 128, 4));
	public final Toggle maps = add(new Toggle("Cull maps",
			"Also cap map frames, which cost the most to draw", true));
	public final Amount mapDistance = add(new Amount("Map distance",
			"Distance cap for frames holding a map", 16, 4, 128, 4));
	public final Toggle keepEmpty = add(new Toggle("Keep empty frames",
			"Never cull frames holding nothing (they're nearly free to draw)", true));
	public final Amount fade = add(new Amount("Fade in",
			"Frames appear gradually over this many blocks before the cap; 0 shows them at once", 4, 0, 32, 1));

	public ItemFrames() {
		super("Item frames", "Leaves out item frames that are far away, for more FPS in storage rooms");
	}

	/**
	 * True when this frame is far enough away to skip. Called from the render
	 * dispatcher's visibility check, so returning true costs us the whole entity:
	 * no extract, no model resolve, no submit.
	 */
	public boolean cull(ItemFrame frame, double cameraX, double cameraY, double cameraZ) {
		if (!isEnabled()) {
			return false;
		}
		double dx = frame.getX() - cameraX;
		double dy = frame.getY() - cameraY;
		double dz = frame.getZ() - cameraZ;
		double distanceSq = dx * dx + dy * dy + dz * dz;
		Limits limits = limits();
		// The frames that stay are asked every frame; most are settled without looking at the item.
		if (distanceSq <= limits.nearestSq()) {
			return false;
		}
		var item = frame.getItem();
		return limits.cull(distanceSq, item.isEmpty(), item.has(net.minecraft.core.component.DataComponents.MAP_ID));
	}

	/** The settings as squares, to be read once per drawn frame rather than for every item frame. */
	public Limits limits() {
		double far = distance.get(), map = mapDistance.get(), nearest = Math.min(far, map);
		double band = fade.get(), solid = nearest - Math.min(band, nearest / 2);
		return new Limits(nearest * nearest, far * far, map * map, maps.get(), keepEmpty.get(), band, solid * solid);
	}

	public record Limits(double nearestSq, double distanceSq, double mapDistanceSq, boolean maps, boolean keepEmpty,
			double fade, double solidSq) {
		/** How much of a frame shows, from 0 at the cap to 1 where the fade ends. At most half of the cap fades. */
		public double shown(double distance, boolean empty, boolean map) {
			if (distance <= solidSq || fade <= 0 || empty && keepEmpty || map && !maps) {
				return 1;
			}
			double cap = Math.sqrt(map ? mapDistanceSq : distanceSq);
			double part = Math.clamp((cap - Math.sqrt(distance)) / Math.min(fade, cap / 2), 0, 1);
			return part * part * (3 - 2 * part);
		}

		public boolean cull(double distance, boolean empty, boolean map) {
			if (distance <= nearestSq || empty && keepEmpty || map && !maps) {
				return false;
			}
			return distance > (map ? mapDistanceSq : distanceSq);
		}
	}
}
