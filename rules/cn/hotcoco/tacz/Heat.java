package cn.hotcoco.tacz;

/** Closed form of TaCZ's per-tick cooling. Idle weapons need no per-tick NBT write. */
public final class Heat {
    private Heat() {}

    public static double remaining(Catalog.Heat model, double start, long elapsedMs, boolean stored) {
        long ticks = Math.clamp(elapsedMs/50, 0, 1_000_000);
        if (stored) return Math.max(0, start - ticks * model.stored());
        int threshold = start >= model.max() ? model.lock() : model.delay();
        long skip = Math.max(0, (threshold-1)/50);
        if (ticks <= skip) return start;
        double sum = (ticks-skip)*(ticks+skip+1)/2d;
        return Math.max(0, start - sum * model.cooling()/200);
    }
}
