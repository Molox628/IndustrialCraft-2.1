package ic2.port.equipment;

/** Experimental JetpackLogic shared by organic fuel, electric and quantum packs. */
record JetpackFlight(double velocityY, float forward, int cost) {
    enum Pack {
        ELECTRIC(.7f, .05f, .1f, 1.28f, 6),
        QUANTUM(1f, .05f, .1f, .9f, 6),
        BIOGAS(1f, .2f, .2f, 1f, 0);

        final float thrust, drop, hoverSpeed, divisor;
        final int overhead;
        Pack(float thrust, float drop, float hoverSpeed, float divisor, int overhead) {
            this.thrust = thrust;
            this.drop = drop;
            this.hoverSpeed = hoverSpeed;
            this.divisor = divisor;
            this.overhead = overhead;
        }
    }

    static JetpackFlight step(int charge, boolean grounded, boolean hover, boolean jump, boolean sneak,
                              double velocityY, double y, int worldHeight) {
        return step(Pack.ELECTRIC, charge, Gear.JETPACK_ELECTRIC.capacity(), grounded,
                hover, jump, sneak, velocityY, y, worldHeight);
    }

    static JetpackFlight step(Pack pack, int charge, int capacity, boolean grounded, boolean hover,
                              boolean jump, boolean sneak, double velocityY, double y, int worldHeight) {
        if (charge <= 0 || capacity <= 0 || !(jump || hover)) return null;
        float power = pack.thrust;
        double fraction = (double)charge / capacity;
        if (fraction <= pack.drop) power = (float)(power * (fraction / pack.drop));
        float forward = .4F * (power * (hover ? 1F : .15F) * 2F);
        int ceiling = (int)(worldHeight / pack.divisor);
        if (y > ceiling - 25) power *= Math.max(0, ceiling - y) / 25;
        double lift = Math.min(velocityY + power * .2F, .6F);
        if (hover) {
            float limit = (jump ? pack.hoverSpeed : 0F) - (sneak ? pack.hoverSpeed : 0F);
            if (lift > limit) lift = Math.max(limit, velocityY);
        }
        int cost = grounded ? 0 : Math.min(charge, pack.overhead + (hover ? 1 : 2));
        return new JetpackFlight(lift, forward, cost);
    }
}
