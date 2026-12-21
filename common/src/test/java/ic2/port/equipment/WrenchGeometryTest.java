package ic2.port.equipment;

import ic2.api.energy.Side;
import org.junit.jupiter.api.Test;

import static ic2.api.energy.Side.*;
import static ic2.port.equipment.WrenchGeometry.*;
import static org.junit.jupiter.api.Assertions.*;

class WrenchGeometryTest {
    @Test void allFacesSelectTheirCentreEdgesAndOppositeCorners() {
        for (Side face : Side.values()) {
            assertEquals(face, hit(face, .5, .5, .5));
            for (double edge : new double[]{0, .25, .75, 1}) {
                boolean low = edge < .5;
                if (face.dx == 0) assertEquals(low ? WEST : EAST, hit(face, edge, .5, .5));
                if (face.dy == 0) assertEquals(low ? DOWN : UP, hit(face, .5, edge, .5));
                if (face.dz == 0) assertEquals(low ? NORTH : SOUTH, hit(face, .5, .5, edge));
                for (double end : new double[]{0, .25, .75, 1}) {
                    double x = face.dx == 0 ? edge : .5;
                    double y = face.dy == 0 ? end : .5;
                    double z = face.dz != 0 ? .5 : face.dx == 0 ? end : edge;
                    assertEquals(face.opposite(), hit(face, x, y, z));
                }
            }
            assertEquals(face, hit(face, .2501, .7499, .7499));
        }
    }

    @Test void altUsesSignedAxisAndSneakingReversesRotation() {
        assertEquals(EAST, legacy(NORTH, UP, true, false));
        assertEquals(WEST, legacy(NORTH, DOWN, true, false));
        assertEquals(NORTH, legacy(UP, EAST, true, false));
        assertEquals(EAST, legacy(UP, SOUTH, true, false));
        for (Side face : Side.values()) for (Side current : Side.values()) {
            assertEquals(face, legacy(current, face, false, false));
            assertEquals(face.opposite(), legacy(current, face, false, true));
            Side next = legacy(current, face, true, false);
            assertEquals(next, legacy(current, face.opposite(), true, true));
            assertEquals(current, legacy(next, face, true, true));
            boolean parallel = face == current || face.opposite() == current;
            assertEquals(parallel, current == next);
            Side result = current;
            for (int i = 0; i < 4; i++) result = legacy(result, face, true, false);
            assertEquals(current, result);
        }
    }

    @Test void malformedCoordinatesCannotChooseAConnection() {
        assertNull(hit(WEST, Double.NaN, 0, .5));
        assertNull(hit(UP, .5, .5, Double.POSITIVE_INFINITY));
        assertNull(hit(EAST, .5, -.1, .5));
        assertNull(hit(NORTH, 1.2, .5, .5));
    }
}
