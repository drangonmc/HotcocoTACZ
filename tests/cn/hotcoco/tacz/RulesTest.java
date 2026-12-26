package cn.hotcoco.tacz;

public final class RulesTest {
    public static void main(String[] args) {
        var catalog = Catalog.load();
        assert catalog.guns().size() == 70;
        assert catalog.ammo().size() == 25;
        assert catalog.parts().size() == 134;
        assert catalog.recipes().size() == 199;
        var m4 = catalog.guns().get("m4a1");
        assert m4.ammo().equals("556x45") && m4.capacity() == 30;
        assert m4.accepts().contains("extended_mag_3");
        assert !m4.accepts().contains("shotgun_extended_mag_3");
        assert catalog.recipes().get("m4a1").cost().get("iron_ingot") == 38;
        System.out.println("PASS catalog");
        var mag = new Magazine(0);
        assert mag.fill(30, 45) == 30;
        assert mag.fire() && mag.rounds() == 29;
        assert mag.fill(30, 0) == 0;
        assert mag.fill(30, 2) == 1;
        assert mag.unload() == 30 && !mag.fire();
        assert mag.fill(60, 3) == 3 && mag.rounds() == 3;
        System.out.println("PASS magazine");
        var rifle = new Loadout(catalog, "m4a1", 0, java.util.List.of("extended_mag_3"));
        assert rifle.capacity() == 60 && rifle.mode().equals("auto");
        assert rifle.damage(6, true) == 10.5 && rifle.damage(70, false) == 4.5;
        assert rifle.reloadTicks(true) == 54 && rifle.reloadTicks(false) == 46;
        assert rifle.cycleMs(false) == 75;
        for (var name : catalog.guns().keySet()) {
            var gun = catalog.guns().get(name);
            assert catalog.ammo().containsKey(gun.ammo());
            for (int i = 0; i < gun.modes().size(); i++) {
                var kit = new Loadout(catalog, name, i, catalog.recipes().get(name).fitted());
                assert kit.damage(1, false) > 0 && kit.cycleMs(false) > 0 : name;
                assert kit.reloadTicks(true) > 0 || kit.singleLoad() : name;
                for (var part : gun.accepts()) {
                    var modified = new Loadout(catalog, name, i, java.util.List.of(part));
                    assert modified.pellets() >= 1 && modified.damage(1, false) > 0 : part;
                }
            }
        }
        try {
            new Loadout(catalog, "m4a1", 0, java.util.List.of("sniper_extended_mag_1"));
            throw new AssertionError("wrong magazine");
        } catch (IllegalArgumentException expected) { }
        System.out.println("PASS loadout and damage");
        var clock = new Trigger();
        clock.press(0, rifle);
        assert clock.due(0) && !clock.due(50);
        assert clock.due(100) && clock.due(150);
        clock.release();
        assert !clock.due(225);
        clock.press(226, new Loadout(catalog, "m4a1", 1, java.util.List.of()));
        assert clock.due(226) && !clock.due(400);
        clock.release();
        var burst = new Loadout(catalog, "m16a4", catalog.guns().get("m16a4").modes().indexOf("burst"), java.util.List.of());
        clock.press(500, burst);
        assert clock.due(500);
        clock.release();
        assert clock.due(600) && clock.due(650) && !clock.due(800);
        clock.press(1100, rifle);
        assert clock.due(1100) && !clock.due(1800) : "lost release must expire";
        System.out.println("PASS input clock");
        var request = new Wire.Request(Wire.Action.RELOAD, 42);
        assert Wire.read(request.bytes()).equals(request);
        assert Wire.read(new byte[8192]) == null;
        assert Wire.read(new byte[]{1, -1, 0, 0, 0, 1}) == null;
        var snap = new Wire.State("m4a1", "semi", 30, 0, 80, 1, 52, 1.25f, .5f, .25f, 4, 0, 0);
        assert Wire.state(snap.bytes()).equals(snap);
        assert Wire.state(new byte[0]) == null;
        System.out.println("PASS wire");
        var path = new Flight(1, 0, 0, 200, .1, .02, .15);
        assert path.alive();
        path.step();
        assert path.x() == 10 && path.y() == 0;
        path.step();
        assert Math.abs(path.x() - 19.8) < 1e-6 && path.y() < 0;
        path.step();
        assert !path.alive();
        System.out.println("PASS trajectory");
        var water = new Flight(1, 0, 0, 100, .1, .02, .5);
        water.step(true);
        water.step(true);
        assert water.x() == 8 && Math.abs(water.y() + .06) < 1e-7;
        System.out.println("PASS water");
        var box = new AmmoStore("556x45", 155, 3);
        var depot = new AmmoStore("", 0, 216);
        assert box.transferTo(depot, 155, 60) == 155;
        assert box.rounds() == 0 && box.ammo().isEmpty();
        assert depot.ammo().equals("556x45") && depot.rounds() == 155;
        assert depot.transferTo(new AmmoStore("9mm", 7, 3), 50, 60) == 0;
        var full = new AmmoStore("556x45", 179, 3);
        assert depot.transferTo(full, 100, 60) == 1 && full.rounds() == 180;
        assert depot.rounds() == 154 && depot.transferTo(depot, 5, 60) == 0;
        System.out.println("PASS storage");
    }
}
