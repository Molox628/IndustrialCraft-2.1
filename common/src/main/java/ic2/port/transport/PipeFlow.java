package ic2.port.transport;

import ic2.api.transport.FluidPort;
import java.util.function.IntUnaryOperator;

/** One TileEntityFluidPipe distribution step. Inputs have already arrived from pumps or other machines. */
final class PipeFlow {
    private final FluidPort source;
    private final Reservoir tank;
    private final FluidPort[] pipes = new FluidPort[6];
    private final IntUnaryOperator[] outlets = new IntUnaryOperator[6];
    private final int[] amounts = new int[6];
    private int pipeCount, outletCount, total;

    PipeFlow(FluidPort source, Reservoir tank) {
        this.source = source;
        this.tank = tank;
        total = tank.amount();
    }

    void pipe(FluidPort neighbor, int amount) {
        if (amount > tank.amount() || amount > 0 && !tank.fluidId().equals(neighbor.fluidId())) return;
        total += amount;
        pipes[pipeCount] = neighbor;
        amounts[pipeCount++] = amount;
    }

    void outlet(FluidPort neighbor) {
        if (neighbor.fill(tank.fluidId(),tank.amount(),true) > 0)
            outlet(amount -> Reservoir.transfer(source,neighbor,amount));
    }

    void outlet(IntUnaryOperator transfer) {
        outlets[outletCount++] = transfer;
    }

    void distribute(IntUnaryOperator nextIndex) {
        // Pipes first equalize absolute volumes, independent of pipe size. Only the flow
        // into non-pipe neighbours is throttled by the transfer rate.
        int average = total / (pipeCount + 1);
        for (int i = 0; i < pipeCount; i++) {
            int deficit = average - amounts[i];
            if (deficit > 0) Reservoir.transfer(source, pipes[i], deficit);
        }
        int spare = total % (pipeCount + 1);
        // Experimental gives rounding remainders to accepting devices. Sending this
        // unit back to a neighbouring pipe can keep it circulating indefinitely.
        if (outletCount == 0) {
            if (spare > 0) singles(pipes,pipeCount,spare,nextIndex,pipe -> Reservoir.transfer(source,pipe,1));
            return;
        }
        int budget = Math.min(Math.min(average + spare,tank.amount()),tank.capacity / 20);
        int share = budget / outletCount;
        if (share == 0) singles(outlets,outletCount,budget,nextIndex,outlet -> outlet.applyAsInt(1));
        else for (int i = 0; i < outletCount; i++) outlets[i].applyAsInt(share);
    }

    /** A leftover milli-bucket goes to a randomly selected side, without replacement. */
    private static <T> void singles(T[] targets, int count, int units, IntUnaryOperator nextIndex,
                                    java.util.function.Consumer<T> send) {
        while (units-- > 0) {
            int i = nextIndex.applyAsInt(count);
            send.accept(targets[i]);
            --count;
            // Legacy ArrayList.remove preserves the iteration order of the other sides.
            System.arraycopy(targets, i + 1, targets, i, count - i);
        }
    }
}
