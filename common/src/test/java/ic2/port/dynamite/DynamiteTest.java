package ic2.port.dynamite;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DynamiteTest {
    @Test void placedAndThrownChargesUseDifferentFusesAndAdhesiveAcceleratesOnContact() {
        assertEquals(100, Dynamite.THROWN);
        assertEquals(40, Dynamite.PLACED);
        assertEquals(5, Dynamite.CHAIN);
        int normal = Dynamite.THROWN, sticky = normal;
        for (int tick = 0; tick < 10; tick++) {
            normal = Dynamite.advance(normal, false, false);
            sticky = Dynamite.advance(sticky, tick >= 4, false);
        }
        assertEquals(90, normal);
        assertEquals(72, sticky);
        assertEquals(1, Dynamite.advance(Dynamite.CHAIN, true, false));
        assertTrue(Dynamite.advance(1, true, false) <= 0);
    }

    @Test void dampeningDoesNotOverflowAndAnAttachedStickStillBurns() {
        assertEquals(2019, Dynamite.advance(20, false, true));
        assertEquals(Integer.MAX_VALUE, Dynamite.advance(Integer.MAX_VALUE, false, true));
        assertEquals(16, Dynamite.advance(20, true, true));
    }

    @Test void pointExplosionHasStrictResistanceCutoff() {
        assertTrue(Dynamite.affected(6));
        assertTrue(Dynamite.affected(Math.nextDown(10f)));
        assertFalse(Dynamite.affected(10));
        assertFalse(Dynamite.affected(1200));
        assertEquals(20, Dynamite.DAMAGE);
    }

    @Test void replacingStickAtSameCoordinatesInvalidatesPreviousLink() {
        var links = new RemoteLinks(new long[0]);
        links.link(-707, 1825);
        links.link(-707, 5281);
        assertFalse(links.unlink(-707, 1825));
        assertArrayEquals(new long[]{-707, 5281}, links.save());
        assertTrue(links.unlink(-707, 5281));
        assertArrayEquals(new long[0], links.save());
        assertThrows(IllegalArgumentException.class, () -> links.link(10, 0));
    }

    @Test void unloadedLinksSurviveFiringAndRoundTripWithoutDuplicateShots() {
        var links = new RemoteLinks(new long[]{1, 10, 2, 20, 3, 30, 3, 30, 5, 0, 7});
        var shots = new ArrayList<Long>();
        links.resolve((pos, token) -> {
            if (pos == 2) return false; // Unloaded.
            if (pos == 1 && token == 10) shots.add(pos);
            return true; // Position 3 is loaded but the stick is gone.
        });
        assertEquals(List.of(1L), shots);
        assertArrayEquals(new long[]{2, 20}, links.save());
        var restored = new RemoteLinks(links.save());
        restored.resolve((pos, token) -> shots.add(pos));
        restored.resolve((pos, token) -> fail("A cleared entry cannot fire again"));
        assertEquals(List.of(1L, 2L), shots);
    }

    @Test void smokeAndExpiryUseTheOrdinaryPostDecrementBeforeContactAdjustment() {
        int count = 0;
        for (int fuse = Dynamite.THROWN; fuse > 0; fuse = Dynamite.advance(fuse, false, false))
            if (Dynamite.smoke(fuse)) count++;
        assertEquals(50, count);
        assertFalse(Dynamite.smoke(Dynamite.THROWN + 1));
        assertFalse(Dynamite.smoke(Dynamite.THROWN));
        assertTrue(Dynamite.smoke(Dynamite.THROWN - 1));
        assertTrue(Dynamite.smoke(1));
        assertFalse(Dynamite.smoke(0));
        assertFalse(Dynamite.smoke(-3));
    }

    @Test void supportRemovedUnderwaterStillCountsAsAContactTickAndAFreeWaterTick() {
        assertEquals(2016, Dynamite.advance(20, true, true, false));
        assertEquals(16, Dynamite.advance(20, true, true, true));
        assertEquals(16, Dynamite.advance(20, true, false, false));
        assertEquals(2019, Dynamite.advance(20, false, true, false));
    }

    @Test void bounceCanReverseAndDoesNotAddHorizontalSpeed() {
        assertEquals(.75F, Dynamite.bounce(0));
        assertEquals(0F, Dynamite.bounce(.75F));
        assertTrue(Dynamite.bounce(Math.nextDown(1F)) > -.25F);
        assertEquals(-.125F, Dynamite.bounce(.875F));
    }
}
