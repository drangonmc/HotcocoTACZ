package cn.hotcoco.tacz;

import com.google.gson.Gson;
import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Shared once per server. No client models, translations, or scripts. */
public record Catalog(Map<String, Gun> guns, Map<String, Integer> ammo,
                      Map<String, Part> parts, Map<String, Recipe> recipes) {
    public record Gun(String category, String ammo, int capacity, int[] extended, String bolt,
                      List<String> modes, Map<String, Map<String, Double>> adjust,
                      int rpm, int burst, int bpm, boolean continuous, double interval, int charge,
                      double damage, double[][] ranges, int pellets, double head, double armor,
                      double speed, double gravity, double drag, double life, int pierce, double impact,
                      double blast, double power, boolean explosive, double fuse, boolean blastPush,
                      Map<String, Double> spread, double pitch, double yaw,
                      double aim, double draw, double empty, double tactical, double cycle,
                      Map<String, Double> timing, double melee, double reach,
                      Strike strike, double bashTime, Map<String, Double> movement, double weight,
                      Map<String, Effects> special, Heat heat, double emptyFeed, double tacticalFeed,
                      double zoom, double proneKick, boolean canProne, boolean canSlide,
                      double sprint, Map<String, Double> push, double igniteTime, int tracer,
                      List<String> factory, Set<String> accepts, Set<String> builtins) {}
    public record Heat(int max, double cost, double cooling, int lock, int delay, double stored,
                       double spread, double rate) {}
    public record Strike(double damage, double distance, double degrees, double windup,
                         double knockback, double cooldown) {}
    public record Effects(double weight, Map<String, double[]> mods, Strike strike, Map<String,Double> push) {}
    public record Part(String slot, Effects effects, String lens, double hideFlash, int silencing, double[] zoom,
                       int level, boolean quiet, double blade, Set<String> fits) {}
    public record Recipe(Map<String, Integer> cost, int amount, List<String> fitted) {}

    public static Catalog load() {
        try (var in = Catalog.class.getResourceAsStream("/catalog.json")) {
            return new Gson().fromJson(new InputStreamReader(Objects.requireNonNull(in), UTF_8), Catalog.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
