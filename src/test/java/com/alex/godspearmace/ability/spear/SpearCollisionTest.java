package com.alex.godspearmace.ability.spear;

import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpearCollisionTest {
    @Test
    void detectsVerticalSpearCrossingStationaryTarget() {
        BoundingBox target = new BoundingBox(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);
        assertEquals(1.2, SpearCollision.segmentAabbEntryDistance(
                target, new Vector(0, 3, 0), new Vector(0, -2, 0)), 1.0E-9);
    }

    @Test
    void detectsHorizontalMovementAcrossTargetHitbox() {
        BoundingBox target = new BoundingBox(1.0, 0.0, -0.5, 2.0, 2.0, 0.5);
        assertEquals(1.0, SpearCollision.segmentAabbEntryDistance(
                target, new Vector(0, 1, 0), new Vector(3, 1, 0)), 1.0E-9);
    }

    @Test
    void detectsSegmentBeginningInsideTarget() {
        BoundingBox target = new BoundingBox(0, 0, 0, 1, 2, 1);
        assertEquals(0.0, SpearCollision.segmentAabbEntryDistance(
                target, new Vector(.5, 1, .5), new Vector(3, 1, .5)), 1.0E-9);
    }

    @Test
    void rejectsSegmentThatMissesTarget() {
        BoundingBox target = new BoundingBox(1, 0, 1, 2, 2, 2);
        assertTrue(Double.isInfinite(SpearCollision.segmentAabbEntryDistance(
                target, new Vector(0, 1, 0), new Vector(3, 1, 0))));
    }

    @Test
    void doesNotTreatTwoInfiniteDistancesAsAHit() {
        assertFalse(SpearCollision.targetBeforeBlock(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
    }

    @Test
    void targetWinsWhenItsIntersectionPrecedesBlockImpact() {
        assertTrue(SpearCollision.targetBeforeBlock(1.0, 2.0));
    }

    @Test
    void wallWinsWhenItPrecedesTargetIntersection() {
        assertFalse(SpearCollision.targetBeforeBlock(2.0, 1.0));
    }

    @Test
    void exactTargetIntersectionIsAllowedWhenNoBlockIsHit() {
        assertTrue(SpearCollision.targetBeforeBlock(1.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void detectsTargetMovementAcrossTheSpearPathUsingSweptBounds() {
        BoundingBox previous = new BoundingBox(1, 0, -0.5, 1.6, 1.8, 0.5);
        BoundingBox current = new BoundingBox(2, 0, -0.5, 2.6, 1.8, 0.5);
        BoundingBox swept = previous.clone().union(current).expand(.2);
        assertTrue(Double.isFinite(SpearCollision.segmentAabbEntryDistance(
                swept, new Vector(0, .9, 0), new Vector(3, .9, 0))));
    }
}
