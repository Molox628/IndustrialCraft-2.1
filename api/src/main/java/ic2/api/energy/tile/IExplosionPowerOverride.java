package ic2.api.energy.tile;

/** Allows a main EU sink or one of its physical ports to override an electrical blast. */
public interface IExplosionPowerOverride {
    /** False retains the block and suppresses the explosion. */
    boolean shouldExplode();

    /** Called only after overload handlers decline. The standard power is 2.5. */
    float getExplosionPower(int tier, float defaultPower);
}
