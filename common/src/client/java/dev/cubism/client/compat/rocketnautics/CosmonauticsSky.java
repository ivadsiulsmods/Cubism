package dev.cubism.client.compat.rocketnautics;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cubism.client.render.CubeSky;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.cubism.cube.SeamLayout;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Rotation;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** The sky of Cosmonautics over a Cubism overworld, and the planet of that overworld as Cosmonautics draws it. */
public final class CosmonauticsSky {
	/** Cosmonautics divides each face of its round planet into this many quads along a side. */
	private static final int SPHERE_GRID = 16;

	private CosmonauticsSky() {}

	/**
	 * The turn to apply to the pose, after the turn of the camera face that Cosmonautics applies, so that its sun stands
	 * where the sun of Cubism lights the camera face and moves the same way. In the overworld Cosmonautics puts its sun
	 * and moon on +Y and -Y and turns them about Z by the time of day, as vanilla does over a flat world. Cubism turns
	 * the cube about its diagonal, so the sky of Cosmonautics takes the frame of the cube sky instead: Y to the sun and
	 * Z to the axis that the sun turns about. Null when nothing needs to turn.
	 */
	public static @Nullable Quaternionf sunAlignment(Level level, CubePlanet planet, AbsoluteDate date, Vec3 camera) {
		Matrix3f celestial = CubeSky.celestial();
		if (CosmonauticsPlanet.layout(level) == null || celestial == null) {
			return null;
		}
		Quaternionf toLocal = toLocal(level, planet, date, new Vector3d(camera.x, camera.y, camera.z));
		Quaternionf sky = new Quaternionf().setFromNormalized(celestial);
		float timeTurn = -level.getTimeOfDay(0.0F) * Mth.TWO_PI;
		return toLocal.conjugate(new Quaternionf()).mul(sky).rotateZ(timeTurn);
	}

	/** True when {@code planet} is a Cubism overworld, whose texture holds its six faces, see {@link CosmonauticsPlanet#atlasStorage}. */
	public static boolean isCube(CubePlanet planet) {
		if (planet.linkedDimension() == null) {
			return false;
		}
		SeamLayout layout = SeamLayout.ofClientLevel(planet.linkedDimension().key());
		return layout != null && layout.hasSpace();
	}

	/** Draws the planet mesh of Cosmonautics with each face on its own part of the texture. */
	public static void renderCube(VertexConsumer builder, Matrix4f matrix, float size, float r, float g, float b, float a, boolean sphere) {
		int grid = sphere ? SPHERE_GRID : 1;
		Vector3d corner = new Vector3d();
		for (int face = 0; face < 6; face++) {
			double[][] corners = CosmonauticsPlanet.meshCorners(face);
			for (int gv = 0; gv < grid; gv++) {
				for (int gu = 0; gu < grid; gu++) {
					float uA = (float) gu / grid;
					float uB = (float) (gu + 1) / grid;
					float vA = (float) gv / grid;
					float vB = (float) (gv + 1) / grid;
					vertex(builder, matrix, corners, corner, uA, vA, size, face, r, g, b, a, sphere);
					vertex(builder, matrix, corners, corner, uA, vB, size, face, r, g, b, a, sphere);
					vertex(builder, matrix, corners, corner, uB, vB, size, face, r, g, b, a, sphere);
					vertex(builder, matrix, corners, corner, uB, vA, size, face, r, g, b, a, sphere);
				}
			}
		}
	}

	/**
	 * Draws Cosmonautics' cloud shells with UVs scaled to the cube planet's radius so small cubes show proportionally
	 * sized cloud formations instead of squeezing an Earth-scale cloud sheet onto each tiny face.
	 */
	public static void renderScaledClouds(
		VertexConsumer builder, Matrix4f matrix, float size, float uOffset, float vOffset,
		float r, float g, float b, float a, boolean sphere, double planetRadius
	) {
		float uvScale = Mth.clamp((float) Math.sqrt(planetRadius / 1536.0), 0.25F, 1.0F);
		int grid = sphere ? SPHERE_GRID : 1;
		Vector3d corner = new Vector3d();
		for (int face = 0; face < 6; face++) {
			double[][] corners = CosmonauticsPlanet.meshCorners(face);
			// Offset each face slightly in the repeating cloud texture so adjacent faces do not mirror identically
			float faceU = uOffset + (face % 3) * 0.37F;
			float faceV = vOffset + (face / 3) * 0.53F;
			for (int gv = 0; gv < grid; gv++) {
				for (int gu = 0; gu < grid; gu++) {
					float uA = (float) gu / grid;
					float uB = (float) (gu + 1) / grid;
					float vA = (float) gv / grid;
					float vB = (float) (gv + 1) / grid;
					cloudVertex(builder, matrix, corners, corner, uA, vA, size, uA * uvScale + faceU, vA * uvScale + faceV, r, g, b, a, sphere);
					cloudVertex(builder, matrix, corners, corner, uA, vB, size, uA * uvScale + faceU, vB * uvScale + faceV, r, g, b, a, sphere);
					cloudVertex(builder, matrix, corners, corner, uB, vB, size, uB * uvScale + faceU, vB * uvScale + faceV, r, g, b, a, sphere);
					cloudVertex(builder, matrix, corners, corner, uB, vA, size, uB * uvScale + faceU, vA * uvScale + faceV, r, g, b, a, sphere);
				}
			}
		}
	}

	private static void cloudVertex(
		VertexConsumer builder, Matrix4f matrix, double[][] corners, Vector3d point, float u, float v, float size,
		float texU, float texV, float r, float g, float b, float a, boolean sphere
	) {
		point.set(
			Mth.lerp(v, Mth.lerp(u, corners[0][0], corners[3][0]), Mth.lerp(u, corners[1][0], corners[2][0])),
			Mth.lerp(v, Mth.lerp(u, corners[0][1], corners[3][1]), Mth.lerp(u, corners[1][1], corners[2][1])),
			Mth.lerp(v, Mth.lerp(u, corners[0][2], corners[3][2]), Mth.lerp(u, corners[1][2], corners[2][2]))
		);
		if (sphere) {
			point.normalize();
		}
		builder.addVertex(matrix, (float) point.x * size, (float) point.y * size, (float) point.z * size)
			.setColor(r, g, b, a)
			.setUv(texU, texV);
	}

	private static void vertex(
		VertexConsumer builder, Matrix4f matrix, double[][] corners, Vector3d point, float u, float v, float size, int face,
		float r, float g, float b, float a, boolean sphere
	) {
		point.set(
			Mth.lerp(v, Mth.lerp(u, corners[0][0], corners[3][0]), Mth.lerp(u, corners[1][0], corners[2][0])),
			Mth.lerp(v, Mth.lerp(u, corners[0][1], corners[3][1]), Mth.lerp(u, corners[1][1], corners[2][1])),
			Mth.lerp(v, Mth.lerp(u, corners[0][2], corners[3][2]), Mth.lerp(u, corners[1][2], corners[2][2]))
		);
		if (sphere) {
			point.normalize();
		}
		builder.addVertex(matrix, (float) point.x * size, (float) point.y * size, (float) point.z * size)
			.setColor(r, g, b, a)
			.setUv(CosmonauticsPlanet.atlasU(face, u), CosmonauticsPlanet.atlasV(face, v));
	}

	/** The turn from the planet frame to the camera face, which Cosmonautics applies before it draws the solar system. */
	private static Quaternionf toLocal(Level level, CubePlanet planet, AbsoluteDate date, Vector3d camera) {
		Pair<TimeStampedPVCoordinates, Rotation> global = DeepSpaceHelper.localPositionToGlobalPositionAndRotation(camera, null, level, planet, date);
		return DeepSpaceHelper.adapt(global.second()).get(new Quaternionf()).conjugate();
	}
}
