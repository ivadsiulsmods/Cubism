package dev.cubism.client.mixin.world;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.client.CrossingCarts;
import dev.cubism.client.CubeFlight;
import dev.cubism.client.debug.LoadTraceClient;
import dev.cubism.debug.LoadTrace;
import dev.cubism.seam.SeamCrossing;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.cube.SeamLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A move across a seam goes far in storage. Vanilla eases an entity through the void between the two regions, and puts
 * the old position of the player on the new one, so the player stood still for a tick. Here the old position goes
 * through the same face motion, and the entity moves on smoothly in the new region.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	/** A seam crossing moves the entity less than this far from where the face motion puts it, in blocks. */
	@Unique private static final double MAX_CROSSING_JUMP = 8.0;
	/** The ticks of vanilla to ease to a teleport. */
	@Unique private static final int EASE_STEPS = 3;
	/** The most ticks a crossing cart takes to catch up with the server, so that a slow cart does not trail far behind. */
	@Unique private static final int MAX_CATCH_UP_STEPS = 8;
	/** Where the player was and its old position, before vanilla puts both on the place of a position packet. */
	@Unique private static @Nullable Vec3 cubism$playerBefore;
	@Unique private static @Nullable Vec3 cubism$playerOldBefore;

	@Inject(method = "handleLogin", at = @At("TAIL"))
	private void cubism$traceLogin(CallbackInfo ci) {
		LoadTrace.event("client: login packet handled");
	}

	/** Vanilla runs the handler again on the main thread. The first run, on the network thread, does not reach the end. */
	@Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
	private void cubism$countChunk(CallbackInfo ci) {
		LoadTraceClient.CHUNK_PACKETS.incrementAndGet();
	}

	@Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V", shift = At.Shift.AFTER))
	private void cubism$traceMovePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (LoadTrace.active()) {
			LoadTrace.event("client: player position packet " + new Vec3(packet.getX(), packet.getY(), packet.getZ()) + " passenger=" + player.isPassenger());
		}
		cubism$playerBefore = player.position();
		cubism$playerOldBefore = new Vec3(player.xo, player.yo, player.zo);
	}

	@Inject(method = "handleTeleportEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V", shift = At.Shift.AFTER))
	private void cubism$traceTeleportEntity(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
		if (LoadTrace.active()) {
			LoadTrace.event("client: teleport entity " + packet.getId() + " to " + new Vec3(packet.getX(), packet.getY(), packet.getZ()));
		}
	}

	/** Vanilla puts the old positions of the player on the new place, and over a crossing the camera stood still for a tick. */
	@WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setPos(DDD)V"))
	private void cubism$carryPlayerOldPosition(Player player, double x, double y, double z, Operation<Void> original) {
		original.call(player, x, y, z);
		Vec3 before = cubism$playerBefore;
		Vec3 oldBefore = cubism$playerOldBefore;
		cubism$playerBefore = null;
		cubism$playerOldBefore = null;
		CrossingCarts.Carried carried = before == null ? null : cubism$carried(player, before, oldBefore);
		if (carried != null) {
			cubism$setOld(player, carried.old());
		}
	}

	/**
	 * A teleport across a seam goes from the region of one face to the region of another, far away in storage, and
	 * vanilla eased the entity there through the void between them. The entity is put back where it was, carried into
	 * the new region, and eases from there to where the server put it, as vanilla eases an ordinary move. A minecart goes
	 * from the rail before an edge to the rail across it, a block or two along the curve, and its client lags behind the
	 * server: the snap moved the rider and turned the edge camera at once.
	 */
	@WrapOperation(method = "handleTeleportEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V"))
	private void cubism$easeAcrossSeam(Entity entity, double x, double y, double z, float yRot, float xRot, int steps, Operation<Void> original) {
		SeamLayout layout = SeamLayout.of(entity.level());
		Vec3 before = entity.position();
		int[] m = layout == null ? null : SeamInteraction.regionMotion(layout, before.x, before.z, x, z);
		if (m == null) {
			original.call(entity, x, y, z, yRot, xRot, steps);
			return;
		}
		Vec3 target = new Vec3(x, y, z);
		cubism$carryRider(entity, SeamInteraction.regionFace(layout, before.x, before.z), SeamInteraction.regionFace(layout, x, z), before.y + entity.getBbHeight() / 2.0);
		CrossingCarts.Carried carried = cubism$carried(entity, before, new Vec3(entity.xo, entity.yo, entity.zo), target);
		if (carried == null) {
			entity.moveTo(x, y, z, yRot, xRot);
			original.call(entity, x, y, z, yRot, xRot, steps);
			return;
		}
		entity.setPos(carried.position());
		cubism$setOld(entity, carried.old());
		entity.setYRot(yRot);
		entity.setXRot(xRot);
		entity.yRotO = yRot;
		entity.xRotO = xRot;
		if (entity instanceof AbstractMinecart cart) {
			CrossingCarts.easing(cart, carried.railWay());
			// The client draws a cart about four ticks behind the server, and vanilla eases to the place of the crossing
			// in three: the cart sped up by a third over the edge, coasted on at that speed, then crawled until the next
			// update. It eases there at the speed it had.
			double step = carried.position().distanceTo(carried.old());
			if (step >= 1.0E-3) {
				steps = Mth.clamp((int) Math.round(carried.position().distanceTo(target) / step), EASE_STEPS, MAX_CATCH_UP_STEPS);
			}
		}
		original.call(entity, x, y, z, yRot, xRot, steps);
	}

	@Unique
	private static void cubism$setOld(Entity entity, Vec3 old) {
		entity.xo = entity.xOld = old.x;
		entity.yo = entity.yOld = old.y;
		entity.zo = entity.zOld = old.z;
	}

	/**
	 * The server turns the look of a rider, but the client ignores the position and look the server sends a player who
	 * rides. The rider then kept the look and the last positions of the old region: the view turned 90 degrees at once
	 * and the camera went through the void between the regions for a tick.
	 */
	@Unique
	private static void cubism$carryRider(Entity vehicle, int from, int to, double pivotY) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && vehicle.hasIndirectPassenger(player)) {
			CubeFlight.carriedAcross(player, from, to, pivotY);
		}
	}

	@Unique
	private static CrossingCarts.@Nullable Carried cubism$carried(Entity entity, Vec3 before, Vec3 oldBefore) {
		return cubism$carried(entity, before, oldBefore, entity.position());
	}

	/**
	 * Where the entity was and its old position, carried into the new region, or null when the move from
	 * {@code before} to {@code after} is no seam crossing.
	 */
	@Unique
	private static CrossingCarts.@Nullable Carried cubism$carried(Entity entity, Vec3 before, Vec3 oldBefore, Vec3 after) {
		SeamLayout layout = SeamLayout.of(entity.level());
		int[] m = layout == null ? null : SeamInteraction.regionMotion(layout, before.x, before.z, after.x, after.z);
		double maxSqr = MAX_CROSSING_JUMP * MAX_CROSSING_JUMP;
		// A new entity has no old position yet: it is at the origin.
		Vec3 turned = m == null ? null : SeamCrossing.turnedFeet(m, entity, before);
		if (turned == null || turned.distanceToSqr(after) > maxSqr || oldBefore.distanceToSqr(before) > maxSqr) {
			return null;
		}
		return new CrossingCarts.Carried(turned, SeamCrossing.turnedFeet(m, entity, oldBefore), cubism$turnedRail(m, entity, before));
	}

	/**
	 * The way along the rail that a cart left, turned into the new region, or null. The cart stands still for a few
	 * ticks after a crossing while the client waits for the server, and without a way it drew flat.
	 */
	@Unique
	private static @Nullable Vec3 cubism$turnedRail(int[] m, Entity entity, Vec3 before) {
		if (!(entity instanceof AbstractMinecart cart)) {
			return null;
		}
		// The way of vanilla, from the front to the back, but by the shape: a point 0.3 blocks along can be past the rail.
		BlockPos pos = BlockPos.containing(before);
		BlockState state = cart.level().getBlockState(pos.below()).is(BlockTags.RAILS) ? cart.level().getBlockState(pos.below()) : cart.level().getBlockState(pos);
		if (!BaseRailBlock.isRail(state)) {
			return null;
		}
		return SeamInteraction.rotate(m, SeamCrossing.railWay(SeamCrossing.railShape(state)));
	}
}
