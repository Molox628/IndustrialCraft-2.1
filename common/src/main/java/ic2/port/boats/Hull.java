package ic2.port.boats;

/** Constants from EntityIC2Boat and EntityBoatElectric, in blocks per tick. */
enum Hull {
    RUBBER("rubber"), CARBON("carbon"), ELECTRIC("electric");

    static final int MOTOR_EU = 4;
    static final String DAMAGED = "broken_rubber_boat";
    final String name;
    Hull(String material) { name = material + "_boat"; }

    String drop(boolean hardLanding) { return hardLanding && this == RUBBER ? DAMAGED : name; }

    static float placementYaw(float yaw) {
        return (((int)Math.floor(yaw * 4F / 360F + .5F) & 3) - 1) * 90F;
    }

    /** The old getTopSpeed methods were unused. The 0.9 drag limits the actual speed. */
    double thrust(boolean left, boolean right, boolean forward, boolean backward, boolean powered) {
        float speed = left != right && !forward && !backward ? .005F : 0;
        if (forward) speed += .04F;
        if (backward) speed -= .005F;
        return speed * (this != ELECTRIC ? 1 : powered && forward ? 1.5 : .25);
    }

    static double buoyancy(double vertical, double submergedFraction) {
        return (vertical + submergedFraction * (.04 / .65)) * .75;
    }
}
