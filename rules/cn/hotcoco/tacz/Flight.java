package cn.hotcoco.tacz;

/** Distances are measured in blocks. One call advances exactly one world tick. */
public final class Flight {
    private double x, y, z, vx, vy, vz;
    private final double gravity, keep;
    private int remaining;

    public Flight(double dx, double dy, double dz, double speed, double gravity, double drag, double lifetime) {
        vx = dx * speed / 20;
        vy = dy * speed / 20;
        vz = dz * speed / 20;
        this.gravity = gravity;
        keep = 1 - drag;
        remaining = Loadout.ticks(lifetime);
    }

    public boolean alive() { return remaining > 0; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }

    public void step() { step(false); }

    public void step(boolean water) {
        x += vx;
        y += vy;
        z += vz;
        double factor = water ? .6 : keep;
        vx *= factor;
        vy = vy * factor - gravity * (water ? .6 : 1);
        vz *= factor;
        remaining--;
    }
}
