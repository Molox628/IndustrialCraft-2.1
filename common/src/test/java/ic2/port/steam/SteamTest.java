package ic2.port.steam;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static ic2.port.steam.SteamMachine.*;
import static ic2.port.steam.SteamMachine.Type.*;
import static org.junit.jupiter.api.Assertions.*;

final class SteamTest {
    private final Random random = new Random(8);
    private final Distributor discard = (fluid, amount, cascade) -> amount;
    private final Distributor blocked = (fluid, amount, cascade) -> 0;

    @Test void boilerWarmupAndPressureControls() {
        var boiler = new Boiler();
        boiler.pressure(999);
        boiler.flow(5000);
        assertEquals(300, boiler.pressure());
        assertEquals(1000, boiler.flow());
        boiler.pressure(-1);
        assertEquals(100f, boiler.target());
        assertEquals(100f, boiler.huPerMb());
        var result = boiler.tick(100, 25, WATER, 3);
        assertEquals(25.05f, boiler.temperature(), .0001f);
        assertEquals(WATER, result.fluid());
        assertEquals(3, result.emitted());
        assertEquals(0, result.consumed());
        boiler.pressure(220);
        assertEquals(374f, boiler.target());
        assertEquals(200f, boiler.huPerMb());
        result = boiler.tick(100, 25, WATER, 3);
        assertEquals(0, result.emitted());
        assertThrows(IllegalArgumentException.class, () -> boiler.tick(1201, 25, WATER, 3));
    }

    @Test void regularSteamWithPlainWaterScalesTheBoiler() {
        var cycle = new SteamMachine(STEAM_GENERATOR);
        cycle.boiler.restore(100, 0, 5, 99995);
        cycle.fill(WATER, 1000, false);
        cycle.boil(500, 25, discard, random);
        assertEquals(STEAM, cycle.emitted);
        assertEquals(500, cycle.rate);
        assertEquals(995, cycle.input.amount());
        assertEquals(100000, cycle.boiler.scale());
        assertEquals(0, cycle.heatDemand());
        cycle.boil(0, 25, discard, random);
        assertEquals(99.99f, cycle.boiler.temperature(), .0001f);
    }

    @Test void coolantVolumeIsConservedAcrossTwoTurbinesAndCondenser() {
        var boiler = new SteamMachine(STEAM_GENERATOR);
        var high = new SteamMachine(STEAM_KINETIC_GENERATOR);
        var low = new SteamMachine(STEAM_KINETIC_GENERATOR);
        var condenser = new SteamMachine(CONDENSER);
        boiler.boiler.restore(374, 220, 1, 0);
        boiler.fill(DISTILLED, 1000, false);
        int total = 0;
        for (int i = 0; i < 1000; i++) {
            boiler.boil(200, 25, (fluid, amount, cascade) -> {
                assertEquals(HOT, fluid);
                return (int) high.fill(fluid, amount, false);
            }, random);
            high.turbine(true, (fluid, amount, cascade) -> {
                assertTrue(cascade);
                assertEquals(STEAM, fluid);
                return (int) low.fill(fluid, amount, false);
            }, random);
            low.turbine(true, (fluid, amount, cascade) -> {
                assertFalse(cascade);
                assertEquals(STEAM, fluid);
                return (int) condenser.fill(fluid, amount, false);
            }, random);
            assertEquals(400, high.takeKinetic(1000, true));
            assertEquals(400, high.takeKinetic(1000, false));
            assertEquals(0, high.takeKinetic(1000, false));
            total += low.takeKinetic(1000, false);
            condenser.condense(0);
        }
        condenser.condense(0);
        assertTrue(total > 180000 && total < 200000);
        assertEquals(0, boiler.input.amount());
        assertEquals(0, boiler.boiler.scale());
        assertEquals(100, low.drain(DISTILLED, 1000, false));
        assertEquals(900, condenser.drain(DISTILLED, 1000, false));
        assertEquals(0, condenser.progress);
    }

    @Test void blockedBoilerCanReturnUnshippedWaterOrVentAndOverheat() {
        var boiler = new SteamMachine(STEAM_GENERATOR);
        boiler.boiler.restore(100, 0, 1, 0);
        boiler.fill(WATER, 100, false);
        boiler.boil(100, 25, blocked, new Random(1));
        assertEquals(100, boiler.input.amount());
        assertTrue(boiler.venting);
        boiler.boil(100, 25, blocked, new Random(0));
        assertEquals(1, boiler.explosion);
        assertEquals(99, boiler.input.amount());
        boiler.boiler.restore(500f, 0, 0, 0);
        boiler.boil(1200, 25, discard, random);
        assertEquals(10, boiler.explosion);
    }

    @Test void coolingExcessHeatMayConsumeExtraWaterWithoutMakingSteam() {
        var b = new Boiler();
        b.restore(110, 0, 40, 0);
        var result = b.tick(1200, 25, WATER, 100);
        assertEquals(1200, result.emitted());
        assertEquals(20, result.consumed());
        assertEquals(108, b.temperature(), .0001f);
    }

    @Test void pressureAndFractionalHeatSurviveRestoringTheBoiler() {
        var original=new Boiler();
        original.restore(237f,110,10,73);
        assertEquals(150f,original.huPerMb());
        assertEquals(237f,original.target());
        var pulse=original.tick(1199,25,WATER,20);
        assertEquals(700,pulse.emitted());
        assertEquals(7,pulse.consumed());
        assertEquals(237.0745f,original.temperature(),.00001f);
        var restored=new Boiler();
        restored.restore(original.temperature(),original.pressure(),original.flow(),original.scale());
        for (int hu:new int[]{2,75,76,0,1,1200}) {
            assertEquals(original.tick(hu,25,WATER,20),restored.tick(hu,25,WATER,20));
            assertEquals(original.temperature(),restored.temperature());
            assertEquals(original.scale(),restored.scale());
        }
        restored.restore(0,300,10,0);
        restored.restore(restored.target(),300,10,0);
        assertEquals(new Boiler.Result(5,HOT,500,false),restored.tick(1200,25,DISTILLED,10));
        assertEquals(0,restored.scale());
    }

    @Test void scalingPersistsWhenAPartialOutletReturnsWholeWaterUnits() {
        var boiler=new SteamMachine(STEAM_GENERATOR);
        boiler.boiler.restore(100f,0,3,99997);
        boiler.fill(WATER,10,false);
        boiler.boil(300,25,(fluid,amount,cascade)->{
            assertEquals(STEAM,fluid);
            assertEquals(300,amount);
            return 101;
        },new Random(1));
        assertEquals(8,boiler.input.amount(),"only 100 of the remaining 199 mB can condense");
        assertTrue(boiler.venting);
        assertEquals(0,boiler.explosion);
        assertEquals(100000,boiler.boiler.scale());
        assertEquals(0,boiler.heatDemand());
        boiler.boil(1200,25,(fluid,amount,cascade)->fail("calcified boiler must not consume heat"),random);
        assertFalse(boiler.active);
        assertEquals(99.99f,boiler.boiler.temperature(),.0001f);
        assertEquals(8,boiler.input.amount());
    }

    @Test void thresholdIsStrictAndWarmupOnlyDrainsAcceptedWater() {
        var boiler=new SteamMachine(STEAM_GENERATOR);
        boiler.boiler.restore(30f,0,4,0);
        boiler.fill(DISTILLED,8,false);
        boiler.boil(100,25,(fluid,amount,cascade)->{
            assertEquals(DISTILLED,fluid);
            assertEquals(4,amount);
            return 1;
        },random);
        assertEquals(7,boiler.input.amount());
        assertFalse(boiler.venting);
        boiler.boiler.restore(499.5f,0,0,0);
        boiler.boil(1000,25,discard,random);
        assertEquals(500f,boiler.boiler.temperature());
        assertEquals(0,boiler.explosion);
        boiler.boil(1,25,discard,random);
        assertEquals(10,boiler.explosion);
    }

    @Test void turbineSeparatesDirtyWaterAndKeepsUncondensedProgress() {
        var turbine=new SteamMachine(STEAM_KINETIC_GENERATOR);
        assertEquals(1000,turbine.fill(WATER,2000,true));
        assertEquals(500,turbine.fill(WATER,500,false));
        assertEquals(0,turbine.fill(DISTILLED,1,false));
        assertEquals(1000,turbine.fill(STEAM,1000,false));
        turbine.turbine(true,blocked,new Random(0));
        assertEquals(1,turbine.explosion);
        assertTrue(turbine.venting);
        assertTrue(turbine.blockedByWater);
        assertEquals(1000,turbine.kinetic);
        assertEquals(100,turbine.progress);
        assertEquals(500,turbine.drain(WATER,500,false));
        turbine.fill(HOT,2,false);
        turbine.turbine(true,discard,random);
        assertFalse(turbine.blockedByWater);
        assertFalse(turbine.throttled);
        assertFalse(turbine.venting);
        assertEquals(8,turbine.kinetic);
        assertEquals(0,turbine.progress);
        assertEquals(1,turbine.output.amount());
        assertEquals(DISTILLED,turbine.fluidId());
    }

    @Test void condenserVentsRequirePowerAndProduceWaterAtTheStartOfTheNextTick() {
        var c = new SteamMachine(CONDENSER);
        c.fill(STEAM, 10000, false);
        c.condense(4);
        assertEquals(10000, c.input.amount());
        c.energy = 160;
        for (int i = 0; i < 20; i++) c.condense(4);
        assertEquals(0, c.energy);
        assertEquals(0, c.input.amount());
        assertEquals(0, c.output.amount());
        c.condense(4);
        assertEquals(100, c.drain(DISTILLED, 1000, false));
    }

    @Test void rotorWearAndCondensateThrottling() {
        var turbine = new SteamMachine(STEAM_KINETIC_GENERATOR);
        turbine.output.fill(DISTILLED, 500, false);
        for (int i = 0; i < 21; i++) {
            turbine.fill(HOT, 100, false);
            turbine.turbine(true, discard, random);
            assertEquals(200, turbine.kinetic);
        }
        assertEquals(1, turbine.wear);
        turbine.output.fill(DISTILLED, 500, false);
        // In IC2 the obstruction is latched on a failed condensate transfer,
        // not by the water level alone. The triggering batch still exhausts steam.
        turbine.fill(STEAM, 1000, false);
        turbine.turbine(true, discard, random);
        assertTrue(turbine.blockedByWater);
        assertTrue(turbine.throttled);
        assertEquals(0, turbine.input.amount());
        assertEquals(100, turbine.progress);
        assertEquals(0, turbine.kinetic);
        turbine.fill(STEAM, 100, false);
        turbine.turbine(true, discard, random);
        assertEquals(0, turbine.kinetic);
        assertEquals(100, turbine.input.amount());
        turbine.drain(DISTILLED, 1000, false);
        for (int i = 0; i < 20; i++) {
            if (i != 0) turbine.fill(STEAM, 100, false);
            turbine.turbine(true, discard, random);
        }
        assertFalse(turbine.blockedByWater);
        assertEquals(2, turbine.wear);
        assertEquals(3, turbine.output.amount());
    }

    @Test void solarDistillationNeedsSunlightAndFreshWater() {
        var solar = new SteamMachine(SOLAR_DISTILLER);
        assertEquals(36, distillationInterval(45));
        assertEquals(72, distillationInterval(25));
        assertEquals(144, distillationInterval(0));
        assertEquals(0, solar.fill(DISTILLED, 10, false));
        assertEquals(10000, solar.fill(WATER, Long.MAX_VALUE, true));
        assertEquals(0, solar.input.amount());
        solar.fill(WATER, 100, false);
        solar.distill(false);
        assertEquals(100, solar.input.amount());
        solar.distill(true);
        assertEquals(99, solar.input.amount());
        assertEquals(1, solar.drain(DISTILLED, 1000, false));
    }

    @Test void repressurizerRequiresHeatAndDistinguishesSteamGrades() {
        var unit = new SteamMachine(STEAM_REPRESSURIZER);
        unit.fill(HOT, 100, false);
        assertEquals(0, unit.fill(STEAM, 10, false));
        unit.repressurize(3);
        assertEquals(96, unit.output.amount());
        assertEquals(70, unit.input.amount());
        unit.repressurize(7);
        unit.fill(STEAM, 10, false);
        unit.repressurize(1);
        assertEquals(336, unit.drain("c:steam", 1000, false));
    }

    @Test void steamRepressurizerCannotInventAProviderOrMixOldSteam() {
        var unit=new SteamMachine(STEAM_REPRESSURIZER);
        unit.fill(STEAM,20,false);
        for (String invalid:new String[]{"",STEAM,HOT,"other:something"}) {
            unit.repressurize(2,invalid);
            assertEquals(20,unit.input.amount());
            assertEquals(0,unit.heat);
            assertEquals(0,unit.output.amount());
        }
        unit.restoreTanks(STEAM,20,"c:steam",32);
        unit.repressurize(2,"other:steam");
        assertEquals(20,unit.input.amount());
        assertEquals(32,unit.drain("c:steam",32,false));
        unit.repressurize(2,"other:steam");
        assertEquals(0,unit.input.amount());
        assertEquals(32,unit.drain("other:steam",32,false));
    }

    @Test void fermenterConsumesBiomassAndHeatWithoutLosingLeftovers() {
        var f = new SteamMachine(FERMENTER);
        assertEquals(0, f.fill(BIOGAS, 1000, false));
        f.fill(BIOMASS, 1000, false);
        for (int i = 0; i < 25; i++) {
            for (int tick = 0; tick < 40; tick++) f.ferment(100);
            assertEquals(400, f.drain(BIOGAS, 1000, false));
        }
        assertEquals(500, f.input.amount());
        assertEquals(fertilizerInterval(), f.progress);
        assertEquals(0, f.heat);
    }

    @Test void externalBiomassAndIC2BiomassAreDifferentFuels() {
        for (var type:new Type[]{SEMIFLUID_GENERATOR,FLUID_HEAT_GENERATOR}) {
            var generator=new SteamMachine(type);
            assertEquals(0,generator.fill(BIOMASS,1000,false));
            assertEquals(1000,generator.fill("c:biomass",1000,true));
            assertEquals(1000,generator.fill(BIOGAS,1000,true));
            assertEquals(0,generator.input.amount());
            assertEquals(type==SEMIFLUID_GENERATOR,generator.accepts("ic2:creosote"));
            generator.restoreTanks(BIOMASS,1,"",0);
            assertEquals(0,generator.fill(BIOMASS,1000,false));
            if (type==SEMIFLUID_GENERATOR) {
                generator.generateEu();
                assertEquals(8,generator.energy);
            } else {
                generator.generateHeat();
                assertEquals(16,generator.heat);
                generator.heat=0;
                generator.generateHeat();
                assertEquals(0,generator.heat);
            }
            assertEquals(0,generator.input.amount());
            assertEquals(0,generator.fill(BIOMASS,1,false));
        }
    }

    @Test void aSavedTankCannotProduceAnUnrelatedFluid() {
        var fermenter=new SteamMachine(FERMENTER);
        fermenter.restoreTanks(WATER,1000,DISTILLED,1000);
        fermenter.ferment(fermentationHeat());
        assertEquals(0,fermenter.input.amount());
        assertEquals(0,fermenter.output.amount());
        assertEquals(0,fermenter.progress);
        var turbine=new SteamMachine(STEAM_KINETIC_GENERATOR);
        turbine.restoreTanks(BIOGAS,10000,BIOGAS,2000);
        turbine.turbine(true,discard,random);
        assertEquals(0,turbine.kinetic);
        var distiller=new SteamMachine(SOLAR_DISTILLER);
        distiller.restoreTanks(WATER,Integer.MAX_VALUE,DISTILLED,-10);
        distiller.distill(true);
        assertEquals(9999,distiller.input.amount());
        assertEquals(1,distiller.output.amount());
    }

    @Test void indivisibleFuelPacketsWaitForStorageAndConserveTheirLastEU() {
        var generator=new SteamMachine(SEMIFLUID_GENERATOR);
        generator.fill("ic2:creosote",7,false);
        generator.energy=31993;
        generator.generateEu();
        assertEquals(7,generator.input.amount());
        generator.energy=0;
        for (int expected:new int[]{8,16,21,21}) {
            generator.generateEu();
            assertEquals(expected,generator.energy);
            assertEquals(21,3*generator.input.amount()+generator.fuel+generator.energy);
        }
    }

    @Test void gasCanSupplyEitherHeatOrElectricity() {
        var heat = new SteamMachine(FLUID_HEAT_GENERATOR);
        var electric = new SteamMachine(SEMIFLUID_GENERATOR);
        heat.fill(BIOGAS, 10, false);
        electric.fill(BIOGAS, 10, false);
        for (int i = 0; i < 20; i++) {
            heat.generateHeat();
            assertEquals(32, heat.heat);
            heat.heat = 0;
            electric.generateEu();
        }
        assertEquals(0, heat.input.amount());
        assertEquals(0, electric.input.amount());
        assertEquals(320, electric.energy);
    }

    @Test void liquidFuelCostsAreExactAtFullAndShortBatchBoundaries() {
        for (int mb:new int[]{1,9,10,11,19,20,21}) {
            var burner=new SteamMachine(FLUID_HEAT_GENERATOR);
            burner.fill(BIOGAS,mb,false);
            for(int tick=1;tick<=mb*2;tick++) {
                burner.generateHeat();
                assertEquals(32,burner.heat);
                assertEquals(tick==mb*2?0:mb-10*(tick/20),burner.input.amount());
                int elapsed=burner.timer;
                burner.generateHeat();
                assertEquals(elapsed,burner.timer,"undrawn heat must pause fuel use");
                burner.heat=0;
            }
            burner.generateHeat();
            assertEquals(0,burner.timer);
            assertEquals(0,burner.heat);
        }
    }
}
