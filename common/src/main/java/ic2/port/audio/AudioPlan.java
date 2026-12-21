package ic2.port.audio;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Sound files are keyed by their original IC2 paths. The manifest maps them to valid modern resource IDs. */
final class AudioPlan {
    static final Map<String, String> FILES = loadFiles();
    static final String INTERRUPT = "Machines/InterruptOne.ogg";
    static final String SCRAP = "Generators/MassFabricator/MassFabScrapSolo.ogg";

    private static Map<String, String> loadFiles() {
        var in = AudioPlan.class.getResourceAsStream("/ic2/audio.tsv");
        if (in == null) throw new IllegalStateException("Missing IC2 audio manifest");
        var files = new LinkedHashMap<String, String>();
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] columns = line.split("\t");
                if (columns.length != 2 || files.put(columns[0], columns[1]) != null)
                    throw new IllegalStateException("Invalid IC2 audio entry " + line);
            }
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
        return Collections.unmodifiableMap(files);
    }

    enum Hand {
        EMPTY(null), SAW("Tools/Chainsaw/ChainsawIdle.ogg"), SABER("Tools/Nanosabre/NanosabreIdle.ogg");
        final String loop;
        Hand(String loop) { this.loop = loop; }
        static Hand select(String id, int mode) {
            return switch (id) {
                case "ic2:chainsaw" -> SAW;
                case "ic2:nano_saber" -> mode == 1 ? SABER : EMPTY;
                default -> EMPTY;
            };
        }
    }

    static String drill(float hardness) {
        return hardness > 1 || hardness < 0 ? "Tools/Drill/DrillHard.ogg" : "Tools/Drill/DrillSoft.ogg";
    }

    static String laser(int mode) {
        return "Tools/MiningLaser/MiningLaser" + switch (mode) {
            case 1 -> "LowFocus";
            case 2 -> "LongRange";
            case 5, 7 -> "Scatter";
            case 6 -> "Explosive";
            default -> "";
        } + ".ogg";
    }

    static String operation(String name) {
        return switch (name) {
            case "macerator" -> "Machines/MaceratorOp.ogg";
            case "extractor" -> "Machines/ExtractorOp.ogg";
            case "compressor" -> "Machines/CompressorOp.ogg";
            case "recycler" -> "Machines/RecyclerOp.ogg";
            // Experimental Canner and SolidCanner return null for both sounds.
            default -> null;
        };
    }

    static String furnace(String name, String phase) {
        return switch (name) {
            case "electric_furnace" -> "Machines/Electro Furnace/ElectroFurnace" + phase + ".ogg";
            case "induction_furnace" -> "Machines/Induction Furnace/Induction" + phase + ".ogg";
            default -> null;
        };
    }

    static String loop(String name) {
        return switch (name) {
            case "generator" -> "Generators/GeneratorLoop.ogg";
            case "geo_generator", "semifluid_generator" -> "Generators/GeothermalLoop.ogg";
            case "wind_generator" -> "Generators/WindGenLoop.ogg";
            case "water_generator" -> "Generators/WatermillLoop.ogg";
            case "nuclear_reactor" -> "Generators/NuclearReactor/NuclearReactorLoop.ogg";
            case "mass_fabricator", "matter_generator" -> "Generators/MassFabricator/MassFabLoop.ogg";
            case "teleporter" -> "Machines/Teleporter/TeleChargedLoop.ogg";
            case "pump" -> "Machines/PumpOp.ogg";
            case "miner" -> "Machines/MinerOp.ogg";
            case "iron_furnace" -> "Machines/IronFurnaceOp.ogg";
            case "terraformer" -> "Terraformers/TerraformerGenericloop.ogg";
            default -> furnace(name, "Loop");
        };
    }

    static boolean observed(String name) {
        return loop(name) != null || operation(name) != null || name.equals("coke_kiln");
    }

    // TileEntityStandardMachine.updateEntityServer events 0..3.
    static final int START = 0, INTERRUPTED = 1, FINISHED = 2, IDLE = 3;
    static int event(String name, boolean wasActive, int before, int after, boolean running) {
        if (operation(name) == null && !name.equals("electric_furnace")) return -1;
        if (!running) return wasActive ? (before > 0 ? INTERRUPTED : IDLE) : -1;
        if (before == 0) return START;
        return after == 0 ? FINISHED : -1;
    }

    /** A late chunk watch has no preceding start packet. Recover the operation once
     * on first sight, but never retrigger it after the clip ends or while paused. */
    static boolean beginOperation(int event, boolean firstObservation, boolean active) {
        return event == START || event < 0 && firstObservation && active;
    }

    static final String TELE_USE = "Machines/Teleporter/TeleUse.ogg";
    static final int COOLDOWN = 20;
    static final int FLASH = 32;

    // The arrival and the departure markers also carry the receiving pad's cooldown.
    static boolean teleportSignal(int data) {
        return data >= 0 && data <= COOLDOWN || data == FLASH || data == (FLASH | COOLDOWN);
    }

    static int matterState(boolean paused, int eu, int scrap) {
        return paused || eu <= 0 ? 0 : scrap > 0 ? 2 : 1;
    }

    /** Maintaining induction heat costs one EU and lights the front. Only a real smelt
     * consumes the additional 15 EU that starts the operating sound. */
    static int inductionState(boolean active, int energyUsed) {
        return active && energyUsed >= 15 ? 1 : 0;
    }

    // The legacy Geiger compares the raw reactor output (unscaled EU/t divided by five).
    // Clientbound block event data is one byte. Six bits hold thousands of hull heat.
    static int reactorData(double rawEuPerTick, int heat) {
        int band = rawEuPerTick <= 0 ? 0 : rawEuPerTick < 200 ? 1 : rawEuPerTick < 400 ? 2 : 3;
        return Math.clamp(heat / 1000, 0, 63) << 2 | band;
    }

    static String geiger(int data) {
        return switch (data & 3) {
            case 1 -> "Generators/NuclearReactor/GeigerLowEU.ogg";
            case 2 -> "Generators/NuclearReactor/GeigerMedEU.ogg";
            case 3 -> "Generators/NuclearReactor/GeigerHighEU.ogg";
            default -> null;
        };
    }

    record Settings(boolean enabled, double volume, double fadeDistance, int sourceCount) {
        Settings {
            volume = Math.clamp(volume, 0, 1);
            enabled &= sourceCount > 6 && volume > 0 && fadeDistance > 0;
        }
        double radius() { return enabled ? 1.2 * fadeDistance : 0; }

        // AudioSourceClient uses a one-block reference distance and 1.2 default source gain.
        double gain(double distance) {
            if (!enabled || distance > radius()) return 0;
            double falloff = distance <= 1 ? 1 : (radius() - distance) / (radius() - 1);
            return 1.2 * volume * falloff;
        }
        float output(double gain) { return (float)(volume * Math.clamp(gain, 0, 1)); }
    }

    private AudioPlan() {}
}
