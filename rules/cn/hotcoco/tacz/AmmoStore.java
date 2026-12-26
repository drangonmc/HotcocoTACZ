package cn.hotcoco.tacz;

/** A box or depot holds one ammo type. Capacity is expressed in stacks of that type. */
public final class AmmoStore {
    private String ammo;
    private int rounds;
    private final int stacks;

    public AmmoStore(String ammo, int rounds, int stacks) {
        if (rounds < 0 || stacks < 1 || rounds > 0 && ammo.isEmpty()) throw new IllegalArgumentException();
        this.ammo = rounds == 0 ? "" : ammo;
        this.rounds = rounds;
        this.stacks = stacks;
    }

    public String ammo() { return ammo; }
    public int rounds() { return rounds; }

    public int transferTo(AmmoStore destination, int limit, int stackSize) {
        if (destination == this || rounds == 0 || limit <= 0 || stackSize <= 0) return 0;
        if (destination.rounds != 0 && !ammo.equals(destination.ammo)) return 0;
        int space = Math.multiplyExact(destination.stacks, stackSize) - destination.rounds;
        int amount = Math.min(space, Math.min(rounds, limit));
        if (amount <= 0) return 0;
        destination.ammo = ammo;
        destination.rounds += amount;
        rounds -= amount;
        if (rounds == 0) ammo = "";
        return amount;
    }
}
