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
        long explosives = catalog.guns().keySet().stream().filter(id ->
                new Loadout(catalog, id, 0, java.util.List.of()).explosive()).count();
        assert explosives == 2 : explosives;
        var normal = new Loadout(catalog, "ai_awp", 0, java.util.List.of());
        var he = new Loadout(catalog, "ai_awp", 0, java.util.List.of("ammo_mod_he"));
        assert !normal.explosive() && he.explosive();
        assert he.fuseTicks() == 4 && he.gun.power() == 25;
        assert new Loadout(catalog,"rpg7",0,java.util.List.of()).fuseTicks()==600;
        assert rifle.damage(32, false) == 6 && rifle.damage(64, false) == 4.5;
        System.out.println("PASS explosive toggle");
        var mrad = new Loadout(catalog, "mrad", 0, java.util.List.of("laser_lopro"));
        assert Math.abs(mrad.value("ads", .2) - .15) < 1e-7;
        assert mrad.value("inaccuracy", 8) == 4 && mrad.weight() == mrad.gun.weight()+1;
        assert Math.abs(rifle.movement("aim") + .15) < .001;
        assert new Loadout(catalog,"db_short",0, java.util.List.of()).shotsPerCycle()==2;
        assert new Loadout(catalog,"db_short",1, java.util.List.of()).shotsPerCycle()==1;
        assert Math.abs(rifle.projectileSpeed(2)-540)<.001;
        assert new Loadout(catalog, "minigun",0,java.util.List.of()).gun.heat().max()==500;
        System.out.println("PASS attachment overrides");
        var m4Stock = new Loadout(catalog,"m4a1",0,java.util.List.of());
        var empty = ReloadPlan.begin(m4Stock,0);
        assert empty.limit() == 30 && empty.duration() == 44;
        assert empty.at(37) == 0 && empty.at(38) == 30 && empty.at(39)==0;
        var fresh = ReloadPlan.begin(m4Stock,27);
        assert fresh.limit()==31 && fresh.at(28)==4 && fresh.duration()==38;
        assert ReloadPlan.begin(m4Stock,31).duration()==0;
        assert ReloadPlan.begin(rifle,30).at(30)==31;
        var clip = ReloadPlan.begin(new Loadout(catalog,"kar98",0,java.util.List.of()),0);
        assert clip.limit()==5 && clip.at(56)==5 && clip.duration()==60;
        var tube = ReloadPlan.begin(new Loadout(catalog,"m1014",0,java.util.List.of()),0);
        assert tube.limit()==7 && tube.at(20)==1 && tube.at(43)==2;
        var revolver=ReloadPlan.begin(new Loadout(catalog,"taurus943",0,java.util.List.of()),3);
        assert revolver.at(16)==-3 && revolver.at(31)==1 && revolver.limit()==8;
        for(var name:catalog.guns().keySet()) {
            var gun = new Loadout(catalog,name,0,catalog.recipes().get(name).fitted());
            for (int start = 0; start <= gun.capacity(); start++) {
                var plan = ReloadPlan.begin(gun,start);
                int loaded = start;
                for (int t=1;t<=plan.duration();t++) {
                    loaded+=plan.at(t);
                    assert loaded>=0 && loaded<=plan.limit():name;
                }
                assert loaded == plan.limit():name;
            }
        }
        System.out.println("PASS reload phases");
        var limits = catalog.guns().get("minigun").heat();
        assert Heat.remaining(limits,500,2450,false)==500;
        assert Heat.remaining(limits,500,2500,false)<500;
        assert Heat.remaining(limits,500,5000,false)>0;
        assert Heat.remaining(limits,500,7500,false)==0;
        assert Heat.remaining(limits,200,1000,true)==135;
        assert Heat.remaining(limits,200,1000,false)==184.25;
        System.out.println("PASS heat curve");
        var compact=Wire.changes(Wire.SHOT,3,29,92000,18);
        assert compact.length==12;
        var applied=Wire.apply(snap,compact);
        assert applied.rounds()==29 && applied.reserve()==92000 && applied.id().equals("m4a1");
        assert Wire.apply(null,compact)==null && Wire.apply(snap,new byte[12])==null;
        assert Wire.apply(null,snap.bytes()).equals(snap);
        System.out.println("PASS compact state");
        assert RackGrid.index(-.3,.3,false)==0;
        assert RackGrid.index(.3,-.3,false)==15;
        assert RackGrid.index(-.3,.3,true)==19;
        var cells=new java.util.HashSet<Integer>();
        for(int k=0;k<32;k++) {
            int id=RackGrid.index((k%4-1.5)*.1875,(1.5-(k/4)%4)*.1875,k>=16);
            assert cells.add(id);
        }
        assert cells.size()==32;
        System.out.println("PASS display slots");
        var rotary=new Loadout(catalog,"minigun",0,java.util.List.of());
        assert rotary.periodMs(0)==50;
        assert rotary.periodMs(500)==41;
        var rapid=new Trigger();
        rapid.press(0,rotary);
        int fired=0;
        for(int t=0;t<500;t+=50) {
            rapid.sustain(t);
            for(int slot=0;slot<2&&rapid.due(t,rotary.periodMs(500));slot++) fired++;
        }
        assert fired==11 : fired;
        assert rapid.due(5010,41)==false;
        var cadence=new Trigger();
        cadence.press(0,burst);
        assert cadence.due(0) && cadence.due(70) && cadence.due(140);
        cadence.release();
        cadence.press(299,burst);
        assert !cadence.due(299) && cadence.due(300);
        System.out.println("PASS burst and heat cadence");
        var awp=new Loadout(catalog,"ai_awp",0,java.util.List.of());
        var lever=new Loadout(catalog,"m1866",0,java.util.List.of());
        assert awp.boltTicks(true)==18 && rifle.boltTicks(true)==0;
        assert lever.boltTicks(true)==9 && lever.boltTicks(false)==5;
        assert lever.feedTicks(true)==7 && lever.feedTicks(false)==4;
        var hold=new Trigger();
        hold.press(0,new Loadout(catalog,"taurus500",0,java.util.List.of()));
        assert !hold.due(200);
        hold.release();
        assert !hold.due(250);
        hold.press(300,new Loadout(catalog,"taurus500",0,java.util.List.of()));
        assert hold.due(550);
        System.out.println("PASS manual action and charge");
        var mark=new Wire.Mark(-29999001,68,219,2,1,.32,.94,0);
        var point=Wire.mark(mark.bytes());
        assert point!=null && point.x()==mark.x() && point.side()==2;
        assert Math.abs(mark.u()-point.u())<.00002 && Math.abs(mark.v()-point.v())<.00002;
        var invalid=mark.bytes();
        invalid[2]=-1;
        assert Wire.mark(invalid)==null && Wire.mark(request.bytes())==null;
        System.out.println("PASS impact positions");
        var countertop=new Wire.Fixture(-19,-60,-1234567,1);
        assert Wire.fixture(countertop.bytes()).equals(countertop);
        assert Wire.fixture(new byte[15])==null;
        assert Wire.fixture(new Wire.Fixture(0,70,5,7).bytes())==null;
        assert Wire.fixture(new Wire.Fixture(3,65,3,0).bytes()).kind()==0;
        System.out.println("PASS station positions");
    }
}
