package dev.cubism.mixin.worldgen;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Climate;

import com.mojang.serialization.JsonOps;
import dev.cubism.debug.LoadTrace;
import dev.cubism.worldgen.CubePregen;
import dev.cubism.worldgen.CubeSettings;
import dev.cubism.worldgen.PlanetMap;
import dev.cubism.cube.SeamLayout;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.Util;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Unique
	private static final Logger cubism$LOGGER = LoggerFactory.getLogger("cubism");

	@Shadow
	@Final
	private static long PREPARE_LEVELS_DEFAULT_DELAY_NANOS;

	@Shadow
	private long nextTickTimeNanos;

	@Unique
	private boolean cubism$newWorld;

	@Unique
	private long cubism$tickStart;

	@Shadow
	public abstract ServerLevel overworld();

	@Shadow
	protected abstract void waitUntilNextTick();

	@Shadow
	public abstract boolean isRunning();


	@Inject(method = "loadLevel", at = @At("HEAD"))
	private void cubism$traceLoadLevel(CallbackInfo ci) {
		// A dedicated server has no client to start the trace.
		LoadTrace.beginIfIdle("server loads the level");
		LoadTrace.event("server: loadLevel start");
	}

	@Inject(method = "createLevels", at = @At("HEAD"))
	private void cubism$traceCreateLevels(CallbackInfo ci) {
		LoadTrace.event("server: createLevels start");
	}

	/** Spawn is chosen only when the world is new. Pre-generation runs only then. */
	@Inject(method = "createLevels", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;setInitialSpawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/storage/ServerLevelData;ZZ)V"))
	private void cubism$markNewWorld(CallbackInfo ci) {
		this.cubism$newWorld = true;
		LoadTrace.event("server: new world, choosing the spawn");
		// The loading screen shows the cube already while the spawn search generates its first chunks.
		SeamLayout layout = SeamLayout.of(this.overworld());
		CubeSettings settings = CubeSettings.of(this.overworld().getChunkSource().getGenerator());
		if (layout != null && CubePregen.supports(settings)) {
			CubePregen.track(this.overworld(), layout, settings).pregenTotal = CubePregen.count(settings);
		}
	}

	@Inject(method = "createLevels", at = @At("TAIL"))
	private void cubism$trackProgress(CallbackInfo ci) {
		SeamLayout layout = SeamLayout.of(this.overworld());
		if (layout != null) {
			CubeSettings settings = CubeSettings.of(this.overworld().getChunkSource().getGenerator());
			LoadTrace.event("server: createLevels done, cube " + settings + ", spawn " + this.overworld().getSharedSpawnPos());
			// In the form of generator-settings. A world keeps the settings it was made with, whatever server.properties says now.
			cubism$LOGGER.info("Cube world settings: {}", CubeSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow());
		} else {
			LoadTrace.event("server: createLevels done, not a cube world");
		}
	}

	/**
	 * Runs like the vanilla wait for the initial chunks that follows it: the server thread runs chunk tasks between
	 * steps, and the load listener shows the progress. A world that stops before this is done loads normally after.
	 */
	@Inject(method = "prepareLevels", at = @At("HEAD"))
	private void cubism$pregenerate(CallbackInfo ci) {
		ServerLevel level = this.overworld();
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return;
		}
		// The map of the planet for the view from space is made on its own threads while the chunks load. A new world
		// waits for it, so the planet shows from the first join.
		CompletableFuture<byte[]> planet = PlanetMap.of(level);
		if (!this.cubism$newWorld) {
			return;
		}
		ChunkPos spawn = new ChunkPos(this.overworld().getSharedSpawnPos());
		CubePregen pregen = CubePregen.start(level, layout, CubeSettings.of(level.getChunkSource().getGenerator()), spawn);
		if (pregen == null) {
			return;
		}
		cubism$LOGGER.info("Generating {} chunk columns of the cube before the first player joins", pregen.total());
		long start = Util.getMillis();
		long lastLog = start;
		// The loading screen fills its bar from the counts in Progress.
		CubePregen.Progress progress = CubePregen.progress();
		if (progress != null) {
			progress.pregenTotal = pregen.total();
		}
		LoadTrace.event("server: pre-generation start, " + pregen.total() + " columns");
		CubePregen.unsyncedWrites = true;
		try {
			while (!pregen.tick() || !planet.isDone()) {
				if (!this.isRunning()) {
					return;
				}
				LoadTrace.serverSample(level, "pre-generation", pregen.describe());
				if (progress != null) {
					progress.pregenDone = pregen.ready();
				}
				if (Util.getMillis() - lastLog > 5000L) {
					lastLog = Util.getMillis();
					cubism$LOGGER.info("Generated {} of {} chunk columns", pregen.done(), pregen.total());
				}
				this.nextTickTimeNanos = Util.getNanos() + PREPARE_LEVELS_DEFAULT_DELAY_NANOS;
				this.waitUntilNextTick();
			}
		} finally {
			CubePregen.unsyncedWrites = false;
		}
		if (progress != null) {
			progress.pregenDone = pregen.total();
			progress.pregenFinished = true;
		}
		LoadTrace.event("server: pre-generation done in " + (Util.getMillis() - start) + " ms");
		cubism$LOGGER.info("Generated {} chunk columns in {} s", pregen.total(), (Util.getMillis() - start) / 1000L);
	}

	@Inject(method = "prepareLevels", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;waitUntilNextTick()V"))
	private void cubism$pollInitialChunks(CallbackInfo ci) {
		LoadTrace.serverSample(this.overworld(), "initial chunks", null);
	}

	@Inject(method = "prepareLevels", at = @At("TAIL"))
	private void cubism$traceReady(CallbackInfo ci) {
		LoadTrace.event("server: initial chunks done, server ready");
	}

	/**
	 * Vanilla searches up to 2048 blocks from the origin for land, which leads into other face regions and the space
	 * between wedges. Here the search stays near the center of the spawn face, away from the mountain rims of the
	 * edges. The fitness is the vanilla one.
	 */
	@WrapOperation(
		method = "setInitialSpawn",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Climate$Sampler;findSpawnPosition()Lnet/minecraft/core/BlockPos;")
	)
	private static BlockPos cubism$spawnOnTopFace(Climate.Sampler sampler, Operation<BlockPos> original, @Local(argsOnly = true) ServerLevel level) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null || sampler.spawnTarget().isEmpty()) {
			return original.call(sampler);
		}
		// Past Huge, the search stays near the face center: a Planetary face has a billion candidate columns.
		int limit = Math.min(layout.radius / 2, 1024);
		int offset = layout.offsetX(CubeSettings.of(level.getChunkSource().getGenerator()).spawnFaceIndex());
		int surface = layout.centerY + layout.radius;
		BlockPos best = new BlockPos(offset, 0, 0);
		long bestFitness = Long.MAX_VALUE;
		for (int x = -limit; x <= limit; x += 16) {
			for (int z = -limit; z <= limit; z += 16) {
				Climate.TargetPoint point = sampler.sample(QuartPos.fromBlock(offset + x), QuartPos.fromBlock(surface), QuartPos.fromBlock(z));
				Climate.TargetPoint surfacePoint = new Climate.TargetPoint(
					point.temperature(), point.humidity(), point.continentalness(), point.erosion(), 0L, point.weirdness()
				);
				long fitness = Long.MAX_VALUE;
				for (Climate.ParameterPoint target : sampler.spawnTarget()) {
					fitness = Math.min(fitness, target.fitness(surfacePoint));
				}
				fitness = fitness * 2048L * 2048L + (long) x * x + (long) z * z;
				if (fitness < bestFitness) {
					bestFitness = fitness;
					best = new BlockPos(offset + x, 0, z);
				}
			}
		}
		return best;
	}

	@Inject(method = "tickServer", at = @At("HEAD"))
	private void cubism$traceTickStart(BooleanSupplier haveTime, CallbackInfo ci) {
		this.cubism$tickStart = Util.getNanos();
		LoadTrace.serverTickStart();
	}

	@Inject(method = "tickServer", at = @At("TAIL"))
	private void cubism$traceTickEnd(BooleanSupplier haveTime, CallbackInfo ci) {
		LoadTrace.serverTick(this.overworld(), Util.getNanos() - this.cubism$tickStart);
	}

	@Inject(method = "stopServer", at = @At("TAIL"))
	private void cubism$stopTracking(CallbackInfo ci) {
		CubePregen.stopTracking();
		SeamLayout.clearServerLevels();
		LoadTrace.end("server stopped");
	}
}
