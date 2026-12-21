package ic2.port.energy;

/**
 * Base item ratings of Experimental machines. TileEntityBlock.addInformation reads
 * the dummy tile's source tier first, then its sink tier. It does not inspect an
 * installed machine or its upgrades. Storage uses the tier of its StorageLayout.
 */
public final class BlockRating {
    private BlockRating() {}

    public static int tier(String name) {
        return switch (name) {
            case "generator", "geo_generator", "rt_generator", "semifluid_generator", "solar_generator",
                 "water_generator", "wind_generator", "fluid_bottler", "pump", "luminator_flat",
                 "magnetizer", "canner", "compressor", "electric_furnace", "extractor", "macerator",
                 "recycler", "solid_canner", "block_cutter", "metal_former", "ore_washing_plant",
                 "crop_harvester", "cropmatron", "miner", "chunk_loader", "batch_crafter" -> 1;
            case "sorting_machine", "tesla_coil", "centrifuge", "induction_furnace", "electrolyzer",
                 "rci_rsh", "rci_lzh" -> 2;
            case "condenser", "advanced_miner", "matter_generator" -> 3;
            case "electric_heat_generator", "electric_kinetic_generator", "fluid_regulator",
                 "terraformer", "replicator", "scanner_machine" -> 4;
            default -> 0;
        };
    }
}
