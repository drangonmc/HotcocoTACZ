package cn.hotcoco.tacz;

/** The inventory is debited only for the amount actually inserted. */
public final class Magazine {
    private int rounds;

    public Magazine(int rounds) {
        if (rounds < 0) throw new IllegalArgumentException("negative rounds");
        this.rounds = rounds;
    }

    public int rounds() { return rounds; }

    public boolean fire() {
        if (rounds == 0) return false;
        rounds--;
        return true;
    }

    public int fill(int capacity, int available) {
        int moved = Math.max(0, Math.min(capacity - rounds, available));
        rounds += moved;
        return moved;
    }

    public int unload() {
        int moved = rounds;
        rounds = 0;
        return moved;
    }
}
