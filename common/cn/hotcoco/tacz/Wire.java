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
        ZOOM, MELEE, CRAWL, INTERACT, SYNC
    }
    private static final Action[] ACTIONS = Action.values();
    public static final int READY=0, SHOT=1, LOADING=2, EMPTY=3, HIT=4, HEAD=5, KILL=6,
            CHECK=7, BASH=8, HOT=9, WELCOME=10, DRAW=11, SWITCH=12;
    public static final int QUIET=1, LASER=2, THERMAL=4, COMPUTE=8, DIGITAL=16, PRONE=32;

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
