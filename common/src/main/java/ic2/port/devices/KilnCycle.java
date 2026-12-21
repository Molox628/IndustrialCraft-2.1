package ic2.port.devices;

/** One twenty-tick check of the coke kiln. An obstructed output pauses a valid operation. */
public record KilnCycle(int progress,String recipe,boolean active,boolean finished) {
    public static final int DURATION=1800, STEP=20;
    public static final String COAL="coal", LOG="log";
    public static int creosote(boolean coal) { return coal ? 500 : 250; }
    public static KilnCycle advance(int progress,String recipe,boolean formed,String input,boolean space) {
        if (!formed) return new KilnCycle(0,"",false,false);
        if (input.isEmpty()) return new KilnCycle(progress,recipe,false,false);
        if (!recipe.isEmpty() && !recipe.equals(input)) progress=0;
        if (!input.equals(COAL) && !input.equals(LOG)) return new KilnCycle(0,"",false,false);
        if (!space) return new KilnCycle(progress,input,false,false);
        if (progress+STEP>=DURATION) return new KilnCycle(0,"",true,true);
        return new KilnCycle(progress+STEP,input,true,false);
    }
}
