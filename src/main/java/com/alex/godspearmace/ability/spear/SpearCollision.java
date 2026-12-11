package com.alex.godspearmace.ability.spear;

import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** Geometry helper for continuous spear-segment versus entity-AABB collision. */
public final class SpearCollision {
    private SpearCollision() { }

    /**
     * Returns the distance from {@code start} to the first point where the
     * complete segment [start,end] intersects {@code box}; infinity means miss.
     * Uses a three-axis slab test, including zero-length and parallel segments.
     */
    /** True only for a finite entity intersection occurring before any block impact. */
    public static boolean targetBeforeBlock(double targetDistance, double blockDistance) {
        return Double.isFinite(targetDistance) && targetDistance >= 0.0
                && targetDistance <= blockDistance + 0.015;
    }

    public static double segmentAabbEntryDistance(BoundingBox box, Vector start, Vector end) {
        if (box == null || start == null || end == null) return Double.POSITIVE_INFINITY;
        Vector delta = end.clone().subtract(start);
        double length = delta.length();
        if (length <= 1.0E-7) return box.contains(start) ? 0.0 : Double.POSITIVE_INFINITY;
        double tMin = 0.0;
        double tMax = 1.0;
        double[] origin = {start.getX(), start.getY(), start.getZ()};
        double[] direction = {delta.getX(), delta.getY(), delta.getZ()};
        double[] minimum = {box.getMinX(), box.getMinY(), box.getMinZ()};
        double[] maximum = {box.getMaxX(), box.getMaxY(), box.getMaxZ()};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(direction[axis]) < 1.0E-9) {
                if (origin[axis] < minimum[axis] || origin[axis] > maximum[axis])
                    return Double.POSITIVE_INFINITY;
                continue;
            }
            double near = (minimum[axis] - origin[axis]) / direction[axis];
            double far = (maximum[axis] - origin[axis]) / direction[axis];
            if (near > far) {
                double swap = near;
                near = far;
                far = swap;
            }
            tMin = Math.max(tMin, near);
            tMax = Math.min(tMax, far);
            if (tMin > tMax) return Double.POSITIVE_INFINITY;
        }
        return tMin <= 1.0 ? tMin * length : Double.POSITIVE_INFINITY;
    }
}
