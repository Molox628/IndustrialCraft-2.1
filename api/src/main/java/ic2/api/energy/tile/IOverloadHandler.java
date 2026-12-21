package ic2.api.energy.tile;

/** Handle an overvoltage pulse. Return true to suppress the normal electrical explosion. */
@FunctionalInterface
public interface IOverloadHandler {
    boolean onOverload(int tier);
}
