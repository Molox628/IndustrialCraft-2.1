package ic2.port.equipment;

/** IC2 2.8.222 GradualRecipe and ArmorDyeingRecipe arithmetic. */
final class SpecialCrafting {
    enum Repair {
        RSH("rsh_condensator", 10_000),
        LZH_REDSTONE("lzh_condensator", 5_000),
        LZH_LAPIS("lzh_condensator", 40_000);

        final String part;
        final int perSlot;

        Repair(String part, int perSlot) {
            this.part = part;
            this.perSlot = perSlot;
        }

        int remainingDamage(int damage, int occupiedSlots) {
            return (int)Math.max(0, damage - (long)perSlot * occupiedSlots);
        }
    }

    // 1.12 EnumDyeColor.getColorComponentValues in wool metadata order, white through black.
    private static final int[] PALETTE = {
            16383998, 16351261, 13061821, 3847130, 16701501, 8439583, 15961002, 4673362,
            10329495, 1481884, 8991416, 3949738, 8606770, 6192150, 11546150, 1908001
    };

    static int dye(int colorId) {
        return PALETTE[colorId];
    }

    static final class Colors {
        private int red, green, blue, brightness, count;

        void add(int color) {
            int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
            red += r;
            green += g;
            blue += b;
            brightness += Math.max(r, Math.max(g, b));
            count++;
        }

        boolean empty() { return count == 0; }

        int result() {
            int r = red / count, g = green / count, b = blue / count;
            int peak = Math.max(r, Math.max(g, b));
            if (peak == 0) return 0;
            float gain = (float)brightness / count;
            return (int)(r * gain / peak) << 16 | (int)(g * gain / peak) << 8 | (int)(b * gain / peak);
        }
    }

    private SpecialCrafting() {}
}
