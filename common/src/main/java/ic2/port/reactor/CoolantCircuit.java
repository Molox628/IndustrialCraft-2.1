package ic2.port.reactor;

import ic2.port.config.ExperimentalConfig;

/** Input and output retain their own identity. A reactor heats either coolant or water. */
public final class CoolantCircuit {
    public static final String COLD="ic2:coolant", HOT="ic2:hot_coolant",
            WATER="minecraft:water", HOT_WATER="ic2:hot_water";
    private final int capacity;
    private final boolean reactor;
    private String inputId,outputId;
    private int input,output;

    public CoolantCircuit(boolean reactor) {
        this.reactor=reactor;
        capacity=reactor ? 10000 : 2000;
        restore(0,0);
    }

    public int input() { return input; }
    public int output() { return output; }
    public String inputId() { return input>0 ? inputId : ""; }
    public String fluidId() { return output>0 ? outputId : ""; }
    private String product() { return !reactor ? COLD : inputId.equals(WATER) ? HOT_WATER : HOT; }

    public static int waterHeat() {
        return Math.clamp(Math.round(ExperimentalConfig.number("balance/energy/fluidconversion/heatExchangerWater",1)),1,100000);
    }
    public int transferable() {
        if (input==0 || output>0 && !product().equals(outputId)) return 0;
        return Math.min(input,capacity-output);
    }
    private boolean allowed(String id) {
        return reactor ? COLD.equals(id) || WATER.equals(id) : HOT.equals(id);
    }
    public int fill(String fluid,long amount,boolean simulate) {
        if (!allowed(fluid) || amount<=0 || input>0 && !inputId.equals(fluid)) return 0;
        int transferred=(int)Math.min(amount,capacity-input);
        if (transferred>0 && !simulate) {
            inputId=fluid;
            input+=transferred;
        }
        return transferred;
    }
    public int drain(String fluid,long amount,boolean simulate) {
        if (output==0 || !outputId.equals(fluid) || amount<=0) return 0;
        int transferred=(int)Math.min(amount,output);
        if (!simulate) output-=transferred;
        return transferred;
    }

    static final int CELL_VOLUME=1000;
    record Cells(boolean emptied,boolean filled) {}
    Cells serviceCells(boolean coldCellReady,boolean emptyCellReady) {
        return serviceCells(coldCellReady ? COLD : "",emptyCellReady);
    }
    Cells serviceCells(String incoming,boolean emptyCellReady) {
        boolean empty=fill(incoming,CELL_VOLUME,true)==CELL_VOLUME;
        boolean fill=emptyCellReady && output>=CELL_VOLUME;
        if (empty) fill(incoming,CELL_VOLUME,false);
        if (fill) drain(outputId,CELL_VOLUME,false);
        return new Cells(empty,fill);
    }
    public void convert(int amount) {
        if (amount<0 || amount>transferable()) throw new IllegalArgumentException("Invalid coolant transfer");
        if (amount==0) return;
        outputId=product();
        input-=amount;
        output+=amount;
    }
    public void restore(int in,int out) { restore(in,out,false,false); }
    public void restore(int in,int out,boolean water,boolean hotWater) {
        if (in<0 || out<0 || in>capacity || out>capacity || !reactor && (water || hotWater))
            throw new IllegalArgumentException("Invalid tank state");
        inputId=!reactor ? HOT : water ? WATER : COLD;
        outputId=!reactor ? COLD : hotWater ? HOT_WATER : HOT;
        input=in;
        output=out;
    }
}
