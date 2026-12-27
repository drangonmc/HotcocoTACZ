package cn.hotcoco.tacz;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Protocol v1. Client input deliberately has no gun, aim coordinates, victim or damage. */
public final class Wire {
    public static final String CHANNEL = "hotcoco:tacz";
    public static final int MAX = 128;
    private static final byte VERSION = 1;
    public enum Action {
        HELLO, DOWN, UP, HOLD, ADS, HIP, RELOAD, UNLOAD, MODE, INSPECT, REFIT,
        ZOOM, MELEE, CRAWL, INTERACT, SYNC, COMPACT, LENS, COLOR
    }
    private static final Action[] ACTIONS = Action.values();
    public static final int READY=0, SHOT=1, LOADING=2, EMPTY=3, HIT=4, HEAD=5, KILL=6,
            CHECK=7, BASH=8, HOT=9, WELCOME=10, DRAW=11, SWITCH=12, BOLT=13, CHARGE=14;
    public static final int QUIET=1, LASER=2, THERMAL=4, COMPUTE=8, DIGITAL=16, PRONE=32,
            WHITE=64, BLACK=128, IRON=256, NIGHT=512, CHAMBER=1024, SLIDING=2048;
    public static final int COLOR_SHIFT=12, INFINITE=1<<16;
    private static final byte DELTA = -1;

    /** Supported only after the client acknowledges the first full state. */
    public static byte[] changes(int event, int ticks, int rounds, int reserve, int heat) {
        return ByteBuffer.allocate(12).put(VERSION).put(DELTA).put((byte)event).putShort((short)ticks)
                .putShort((short)rounds).putInt(reserve).put((byte)heat).array();
    }

    public static State apply(State base, byte[] bytes) {
        if (bytes.length != 12) return state(bytes);
        if (base == null || bytes[0]!=VERSION || bytes[1]!=DELTA) return null;
        var in = ByteBuffer.wrap(bytes,2,10);
        int event=in.get(), ticks=in.getShort(), rounds=in.getShort(), reserve=in.getInt(), heat=in.get();
        if (event < 0 || event > SWITCH || ticks<0 || rounds<0 || reserve<0 || heat<0 || heat>100) return null;
        return new State(base.id, base.mode, base.capacity, rounds, reserve, event, ticks, base.zoom,
                base.pitch, base.yaw, base.flags, heat, base.speed);
    }

    /** Server to client only. Integer coordinates avoid jitter near the world border. */
    public record Mark(int x,int y,int z,int side,int surface,double u,double v,double w) {
        private static short packed(double value) { return (short)Math.round(Math.clamp(value,0,1)*65535); }
        public byte[] bytes() {
            return ByteBuffer.allocate(22).put(VERSION).put((byte)-2).put((byte)side).put((byte)surface)
                    .putInt(x).putInt(y).putInt(z).putShort(packed(u)).putShort(packed(v)).putShort(packed(w)).array();
        }
    }
    public static Mark mark(byte[] bytes) {
        if (bytes.length!=22 || bytes[0]!=VERSION || bytes[1]!=-2) return null;
        var b=ByteBuffer.wrap(bytes,2,20);
        int face=b.get(),surface=b.get();
        if(face<0||face>5||surface<0||surface>3) return null;
        return new Mark(b.getInt(),b.getInt(),b.getInt(),face,surface,
                b.getChar()/65535d,b.getChar()/65535d,b.getChar()/65535d);
    }

    public static final java.util.List<String> STATIONS=java.util.List.of(
            "gun_bench","ammo_bench","part_bench","iron_storage","gold_storage","diamond_storage");
    /** kind=0 removes the visual. Only known, local definitions can ever be requested. */
    public record Fixture(int x,int y,int z,int kind) {
        public byte[] bytes() {
            return ByteBuffer.allocate(15).put(VERSION).put((byte)-3).putInt(x).putInt(y).putInt(z).put((byte)kind).array();
        }
    }
    public static Fixture fixture(byte[] packet) {
        if (packet.length!=15 || packet[0]!=VERSION || packet[1]!=-3) return null;
        int kind=Byte.toUnsignedInt(packet[14]);
        if(kind>STATIONS.size()) return null;
        var b=ByteBuffer.wrap(packet,2,12);
        return new Fixture(b.getInt(),b.getInt(),b.getInt(),kind);
    }

    public record Request(Action action, int seq) {
        public byte[] bytes() {
            return ByteBuffer.allocate(6).put(VERSION).put((byte) action.ordinal()).putInt(seq).array();
        }
    }

    public static Request read(byte[] bytes) {
        if (bytes.length != 6 || bytes[0] != VERSION) return null;
        int action = Byte.toUnsignedInt(bytes[1]);
        int seq = ByteBuffer.wrap(bytes, 2, 4).getInt();
        return action < ACTIONS.length && seq > 0 ? new Request(ACTIONS[action], seq) : null;
    }

    public record State(String id, String mode, int capacity, int rounds, int reserve, int event,
                        int ticks, float zoom, float pitch, float yaw, int flags, int heat, int speed) {
        public byte[] bytes() {
            var name = id.getBytes(StandardCharsets.US_ASCII);
            var fire = mode.getBytes(StandardCharsets.US_ASCII);
            return ByteBuffer.allocate(35 + name.length + fire.length).put(VERSION)
                    .put((byte) name.length).put(name).put((byte) fire.length).put(fire)
                    .putShort((short) capacity).putShort((short) rounds).putInt(reserve)
                    .put((byte) event).putShort((short) ticks).putFloat(zoom).putFloat(pitch)
                    .putFloat(yaw).putInt(flags).put((byte) heat).putInt(speed).array();
        }
    }

    public static State state(byte[] bytes) {
        if (bytes.length < 35 || bytes.length > MAX || bytes[0] != VERSION) return null;
        var input = ByteBuffer.wrap(bytes);
        input.get();
        int n = Byte.toUnsignedInt(input.get());
        if (n > bytes.length - 35) return null;
        String id = new String(bytes, 2, n, StandardCharsets.US_ASCII);
        input.position(2 + n);
        int m = Byte.toUnsignedInt(input.get());
        if (n + m + 35 != bytes.length) return null;
        String mode = new String(bytes, 3 + n, m, StandardCharsets.US_ASCII);
        input.position(3 + n + m);
        return new State(id, mode, input.getShort(), input.getShort(), input.getInt(),
                input.get(), input.getShort(), input.getFloat(), input.getFloat(),
                input.getFloat(), input.getInt(), input.get(), input.getInt());
    }
}
