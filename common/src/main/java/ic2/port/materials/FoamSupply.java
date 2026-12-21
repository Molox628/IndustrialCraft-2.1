package ic2.port.materials;

/** ItemSprayer counts full shots in each tank separately, then drains the pack first in mB. */
record FoamSupply(int tool, int pack) {
    static final int SHOT = 100, TOOL = 8000, PACK = 80000;

    boolean valid() { return tool >= 0 && tool <= TOOL && pack >= 0 && pack <= PACK; }
    int limit(boolean single) {
        return valid() ? Math.min(single ? 1 : 10, tool / SHOT + pack / SHOT) : 0;
    }
    FoamSupply after(int placed) {
        if (!valid() || placed < 0 || placed > limit(false)) throw new IllegalArgumentException("Invalid foam consumption");
        int amount = placed * SHOT, fromPack = Math.min(pack,amount);
        return new FoamSupply(tool - (amount - fromPack),pack - fromPack);
    }
}
