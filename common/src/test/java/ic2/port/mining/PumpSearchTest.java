package ic2.port.mining;

import ic2.port.mining.PumpSearch.Point;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PumpSearchTest {
    @Test void preferTheTopAndSearchWestFirst() {
        var upper = new Point(0, 3, 0);
        assertEquals(upper, PumpSearch.source(p -> p.x() == 0 && p.z() == 0 && p.height() <= 3 ? 0 : -1));
        assertEquals(new Point(-1, 0, 0), PumpSearch.source(p -> p.height() == 0 ? 0 : -1));
        assertEquals(new Point(0, 0, 0), PumpSearch.source(p -> p.equals(new Point(0,0,0)) ? 0 : -1));
    }
    @Test void climbAgainstTheCurrentAndThenFollowTheWeakerDecay() {
        var end = new Point(3, 1, 0);
        var river = Map.of(new Point(0,0,0), 9, new Point(1,1,0), 2,
                new Point(2,1,0), 1, end, 0);
        assertEquals(end, PumpSearch.source(p -> river.getOrDefault(p,-1)));
        assertNull(PumpSearch.source(p -> -1));
    }
    @Test void aLongOutflowCannotHideItsOwnSource() {
        assertEquals(new Point(0,0,0), PumpSearch.source(
                p -> p.x() >= 0 && p.x() <= 7 && p.height() == 0 && p.z() == 0 ? p.x() : -1));
    }
    @Test void boundedEvenInAnInfiniteStreamWithNoSource() {
        int[] visits = {0};
        assertNull(PumpSearch.source(p -> { visits[0]++; return 1; }));
        assertTrue(visits[0] <= 64 * (9 + 4) + 26);
    }
}
