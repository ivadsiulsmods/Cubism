package dev.cubism.seam;

import com.mojang.math.OctahedralGroup;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Block shapes turned about the block center, as a block of one face shows in the frame of the next. */
public final class TurnedShapes {
	/** Each shape of a block state is one object, so the turned shapes are kept by shape. */
	private static final Map<VoxelShape, Map<OctahedralGroup, VoxelShape>> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

	private static final Map<OctahedralGroup, Matrix3f> MATRICES = new EnumMap<>(OctahedralGroup.class);

	static {
		for (OctahedralGroup group : OctahedralGroup.values()) {
			Vec3i x = group.rotate(Direction.EAST).getNormal();
			Vec3i y = group.rotate(Direction.UP).getNormal();
			Vec3i z = group.rotate(Direction.SOUTH).getNormal();
			MATRICES.put(group, new Matrix3f(x.getX(), x.getY(), x.getZ(), y.getX(), y.getY(), y.getZ(), z.getX(), z.getY(), z.getZ()));
		}
	}

	private TurnedShapes() {}

	/**
	 * The matrix of a block rotation, built from where it turns each axis. In 1.21.1, the transformation of an
	 * OctahedralGroup that swaps axes is not a rotation: SymmetricGroup3 sets its entries over an identity matrix.
	 * The matrix must not be changed.
	 */
	public static Matrix3f matrix(OctahedralGroup rotation) {
		return MATRICES.get(rotation);
	}

	public static VoxelShape rotate(VoxelShape shape, OctahedralGroup rotation) {
		if (rotation == OctahedralGroup.IDENTITY || shape.isEmpty()) {
			return shape;
		}
		Map<OctahedralGroup, VoxelShape> turned = CACHE.computeIfAbsent(shape, s -> Collections.synchronizedMap(new EnumMap<>(OctahedralGroup.class)));
		return turned.computeIfAbsent(rotation, r -> turn(shape, r));
	}

	private static VoxelShape turn(VoxelShape shape, OctahedralGroup rotation) {
		Matrix3f matrix = matrix(rotation);
		VoxelShape result = Shapes.empty();
		for (AABB box : shape.toAabbs()) {
			Vector3f a = matrix.transform(new Vector3f((float) box.minX - 0.5F, (float) box.minY - 0.5F, (float) box.minZ - 0.5F));
			Vector3f b = matrix.transform(new Vector3f((float) box.maxX - 0.5F, (float) box.maxY - 0.5F, (float) box.maxZ - 0.5F));
			result = Shapes.joinUnoptimized(result, Shapes.box(
				snap(Math.min(a.x, b.x) + 0.5), snap(Math.min(a.y, b.y) + 0.5), snap(Math.min(a.z, b.z) + 0.5),
				snap(Math.max(a.x, b.x) + 0.5), snap(Math.max(a.y, b.y) + 0.5), snap(Math.max(a.z, b.z) + 0.5)
			), BooleanOp.OR);
		}
		return result.optimize();
	}

	/** Shapes are on a grid of sixteenths, which the float matrix misses by a rounding error. */
	private static double snap(double value) {
		double scaled = value * 16.0;
		double rounded = Math.rint(scaled);
		return Math.abs(scaled - rounded) < 1.0E-4 ? rounded / 16.0 : value;
	}
}
