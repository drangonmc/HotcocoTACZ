package cn.hotcoco.tacz;

/** Milliseconds on a monotonic server clock. No catch-up volleys after a lag spike. */
public final class Trigger {
    private long next, lease;
    private int gap, count, left, cooldown, charge;
    private boolean repeats, held;

    public void press(long now, Loadout gun) {
        if (held || left > 0) return;
        held = true;
        sustain(now);
        boolean burst = gun.mode().equals("burst");
        repeats = gun.mode().equals("auto") || (burst && gun.gun.continuous());
        left = count = burst ? gun.gun.burst() : 1;
        cooldown = gun.cycleMs(false);
        gap = Math.max(1, 60000 / gun.gun.bpm());
        charge = gun.gun.charge();
        next = Math.max(now + charge * 50L, next);
    }

    public void sustain(long now) { lease = now + 500; }

    public boolean due(long now) {
        if (now > lease) cancel();
        if (left == 0 && held && repeats) left = count;
        if (left == 0 || now < next) return false;
        int delay = --left > 0 ? gap : cooldown;
        next = Math.max(now - 49, next) + delay;
        return true;
    }

    public boolean active() { return left > 0 || (held && repeats); }
    public void release() {
        held = false;
        if (charge > 0) left = 0;
    }
    public void cancel() { held = false; left = 0; }
    public void delay(long until) { next = Math.max(next, until); }
}
