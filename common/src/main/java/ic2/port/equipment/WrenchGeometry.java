package ic2.port.equipment;

import ic2.api.energy.Side;

/** The new wrench uses the centre, four edges and four corners of the hit face.
 * Coordinates are in local block space and deliberately do not depend on view direction.
 */
public final class WrenchGeometry {
    public static final float LOW = .25f, HIGH = .75f;

    /** Reject nonsensical packet coordinates instead of silently choosing an edge. */
    public static Side hit(Side face, double x, double y, double z) {
        if (!valid(x) || !valid(y) || !valid(z)) return null;
        return segment(face, (float)(face.dx != 0 ? z : x), (float)(face.dy != 0 ? z : y));
    }

    private static boolean valid(double value) { return value >= -1e-5 && value <= 1.00001; }

    public static Side segment(Side face, float u, float v) {
        boolean edgeU = u <= LOW || u >= HIGH;
        boolean edgeV = v <= LOW || v >= HIGH;
        if (edgeU && edgeV) return face.opposite();
        if (edgeU) {
            if (face.dx != 0) return u <= LOW ? Side.NORTH : Side.SOUTH;
            return u <= LOW ? Side.WEST : Side.EAST;
        }
        if (edgeV) {
            if (face.dy != 0) return v <= LOW ? Side.NORTH : Side.SOUTH;
            return v <= LOW ? Side.DOWN : Side.UP;
        }
        return face;
    }

    /** Old and electric wrenches rotate around the signed hit normal when Alt is held. */
    public static Side legacy(Side current, Side face, boolean alt, boolean sneaking) {
        if (!alt) return sneaking ? face.opposite() : face;
        Side axis = sneaking ? face.opposite() : face;
        int x = current.dy * axis.dz - current.dz * axis.dy;
        int y = current.dz * axis.dx - current.dx * axis.dz;
        int z = current.dx * axis.dy - current.dy * axis.dx;
        for (Side direction : Side.values())
            if (direction.dx == x && direction.dy == y && direction.dz == z) return direction;
        return current; // Parallel to the rotation axis.
    }

    private WrenchGeometry() {}
}
