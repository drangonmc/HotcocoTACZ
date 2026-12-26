package cn.hotcoco.tacz;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Read-only, client-local motion parameters. No target or damage is sent to the server. */
record Handling(double gravity, double drag, double life, float seconds, float zoom, String group) {
    private static final Map<String,Handling> DATA = load();
    static final Handling FALLBACK = new Handling(.15,.015,1,.2f,1.3f,"rifle");

    static boolean known(String name) { return DATA.containsKey(name); }
    static Handling of(String name) { return DATA.getOrDefault(name,FALLBACK); }

    private static Map<String,Handling> load() {
        var table = new HashMap<String,Handling>();
        try (var in = Handling.class.getResourceAsStream("/handling.json")) {
            var root = JsonParser.parseReader(new InputStreamReader(in,UTF_8)).getAsJsonObject();
            for (var entry : root.entrySet()) {
                var row = entry.getValue().getAsJsonArray();
                table.put(entry.getKey(),new Handling(row.get(0).getAsDouble(),row.get(1).getAsDouble(),
                        row.get(2).getAsDouble(),row.get(3).getAsFloat(),row.get(4).getAsFloat(),row.get(5).getAsString()));
            }
        } catch(IOException e) { throw new UncheckedIOException(e); }
        return Map.copyOf(table);
    }

    /** Integrate the same discrete flight as the server, including a fractional last step. */
    double drop(int meters, int speed) {
        double x=0, y=0, dx=speed/20d, dy=0;
        for(int t=0;t<Math.ceil(20*life);t++) {
            if (x+dx>=meters && dx>0) return y+dy*(meters-x)/dx;
            x+=dx; y+=dy;
            dx*=1-drag;
            dy=dy*(1-drag)+gravity;
        }
        return Double.NaN;
    }
}
