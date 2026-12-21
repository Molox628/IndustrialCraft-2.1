package ic2.port.devices;

/** TileEntityPersonalChest advances a ten-step hinge and sounds the latch at half closing. */
public final class SafeDoor {
    public enum Sound { NONE, OPEN, CLOSE }
    private int previous, step;

    public Sound tick(boolean open) {
        previous=step;
        step=Math.clamp(step+(open ? 1 : -1),0,10);
        if (previous==0 && step>0) return Sound.OPEN;
        if (previous>=5 && step<5) return Sound.CLOSE;
        return Sound.NONE;
    }
    public float angle(float partial) {
        float t=(previous+(step-previous)*Math.clamp(partial,0,1))/10f;
        return -90*t*t*t;
    }
}
