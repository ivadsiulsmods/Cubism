package dev.cubism.compat.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.equipment.blueprint.BlueprintEntity;
import net.minecraft.world.entity.Entity;

/**
 * Create entities that are bound to world blocks, controllers or track graphs. Teleporting them across a cube seam
 * detaches them from their anchor and breaks the contraption or train. Minecart contraptions still cross as passengers
 * of their minecart.
 */
public final class CreateAnchors {
	private CreateAnchors() {}

	public static boolean isAnchored(Entity entity) {
		return entity instanceof AbstractContraptionEntity
			|| entity instanceof SeatEntity
			|| entity instanceof SuperGlueEntity
			|| entity instanceof BlueprintEntity;
	}
}
