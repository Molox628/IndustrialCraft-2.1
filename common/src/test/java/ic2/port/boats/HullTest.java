package ic2.port.boats;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HullTest {
    @Test void fixedCardinalLaunchAnglesFollowTheOldOffset() {
        assertEquals(-90, Hull.placementYaw(0));
        assertEquals(-90, Hull.placementYaw(44.99F));
        assertEquals(0, Hull.placementYaw(45));
        assertEquals(90, Hull.placementYaw(180));
        assertEquals(180, Hull.placementYaw(-90));
    }

    @Test void forwardMotorUsesFourEuAndScalesPaddleImpulse() {
        assertEquals(4, Hull.MOTOR_EU);
        assertEquals(.04, Hull.RUBBER.thrust(false, false, true, false, false), 1e-8);
        assertEquals(.04, Hull.CARBON.thrust(false, false, true, false, true), 1e-8);
        assertEquals(.01, Hull.ELECTRIC.thrust(false, false, true, false, false), 1e-8);
        assertEquals(.06, Hull.ELECTRIC.thrust(false, false, true, false, true), 1e-8);
        assertEquals(-.00125, Hull.ELECTRIC.thrust(false, false, false, true, true), 1e-8);
        assertEquals(.00125, Hull.ELECTRIC.thrust(false, true, false, false, true), 1e-8);
        assertEquals(0, Hull.ELECTRIC.thrust(true, true, false, false, true), 1e-8);
    }

    @Test void weightAndUpthrustBalanceAtSixtyFivePercentImmersion() {
        assertEquals(0, Hull.buoyancy(-.04, .65), 1e-9);
        assertTrue(Hull.buoyancy(-.04, .9) > 0);
        assertTrue(Hull.buoyancy(-.04, .2) < 0);
    }

    @Test void onlyRubberDamagesOnHardLanding() {
        assertEquals("broken_rubber_boat", Hull.RUBBER.drop(true));
        for (var hull : Hull.values()) assertEquals(hull.name, hull.drop(false));
        assertEquals("carbon_boat", Hull.CARBON.drop(true));
        assertEquals("electric_boat", Hull.ELECTRIC.drop(true));
    }

    @Test void theUnusedLegacySpeedLimitDoesNotClipSteadyRowing() {
        for (var hull : Hull.values()) {
            for (boolean powered : new boolean[]{false, true}) {
                double v = 0;
                for (int i = 0; i < 250; i++)
                    v = v * .9F + hull.thrust(false, false, true, false, powered);
                assertEquals(hull != Hull.ELECTRIC ? .4 : powered ? .6 : .1, v, 1e-6);
            }
        }
        assertEquals(.0525, Hull.ELECTRIC.thrust(true, false, true, true, true), 1e-7);
        assertEquals(.00875, Hull.ELECTRIC.thrust(false, true, true, true, false), 1e-7);
        assertEquals(0, Hull.CARBON.thrust(true, true, false, false, true));
    }
}
