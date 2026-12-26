package cn.hotcoco.tacz;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.util.Vector;
import org.bukkit.util.RayTraceResult;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;

/** Every shot stays with the shooter's region. No projectiles, chunk tickets or global world scans. */
final class Ballistics implements Listener {
    private final boolean pvp, alert;
    private final double scale, speed;
    private final Surfaces surfaces;
    private final boolean smoke;
    private final Set<String> excluded;
    double speedMultiplier() { return speed; }
    private final ThreadLocal<Impact> applying = new ThreadLocal<>();
    private static final class Impact {
        final Player source;
        final LivingEntity victim;
        final double armor;
        boolean accepted;
        Impact(Player source, LivingEntity victim, double armor) {
            this.source = source;
            this.victim = victim;
            this.armor = armor;
        }
    }

    Ballistics(HotcocoTACZ plugin) {
        var cfg = plugin.getConfig();
        pvp = cfg.getBoolean("pvp");
        speed = Math.clamp(cfg.getDouble("bullets.speed",2),.1,4);
        surfaces = new Surfaces(cfg);
        smoke = cfg.getBoolean("bullets.smoke",true);
        excluded = Set.copyOf(cfg.getStringList("bullets.ignore-entities"));
        alert = cfg.getBoolean("alert-hostiles");
        scale = Math.clamp(cfg.getDouble("damage-scale", 1), 0, 10);
    }

    boolean isApplying(Player shooter) {
        var hit = applying.get();
        return hit != null && hit.source == shooter;
    }

    // Only change the armor share of our own event. Other plugins may still cancel the hit.
    @SuppressWarnings({"removal", "deprecation"})
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void armor(EntityDamageByEntityEvent event) {
        var hit = applying.get();
        if (hit == null || event.getDamager() != hit.source || event.getEntity() != hit.victim) return;
        var armor = EntityDamageEvent.DamageModifier.ARMOR;
        if (hit.armor > 0 && event.isApplicable(armor))
            event.setDamage(armor, event.getDamage(armor) * (1 - hit.armor));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void observe(EntityDamageByEntityEvent event) {
        var hit = applying.get();
        if (hit != null && event.getDamager() == hit.source && event.getEntity() == hit.victim)
            hit.accepted = event.getFinalDamage() > 0;
    }

    private boolean canHit(Player shooter, Entity target) {
        if (target == shooter || !Bukkit.isOwnedByCurrentRegion(target) || target.isDead()) return false;
        if (!excluded.isEmpty() && excluded.contains(target.getType().getKey().toString())) return false;
        if (target instanceof Player other) {
            if (!pvp || !shooter.getWorld().getPVP() || other.getGameMode() == GameMode.SPECTATOR
                    || other.getGameMode() == GameMode.CREATIVE || !shooter.canSee(other)) return false;
            var team = shooter.getScoreboard().getEntryTeam(shooter.getName());
            return team == null || team.allowFriendlyFire() || !team.hasEntry(other.getName());
        }
        return target instanceof LivingEntity && !(target instanceof ArmorStand);
    }

    private int damage(Player shooter, LivingEntity target, Loadout kit, double amount,
                       boolean head, Vector direction, boolean melee) {
        if (amount <= 0 || scale == 0 || !canHit(shooter, target)) return Wire.READY;
        double armor = melee ? 0 : kit.value("armor_ignore", kit.gun.armor());
        if (!melee && kit.fitted.contains("ammo_mod_fmj")) armor *= armor > .5 ? 1.5 : 1.75;
        var hit = new Impact(shooter, target, Math.clamp(armor, 0, 1));
        int old = target.getNoDamageTicks();
        applying.set(hit);
        try {
            target.setNoDamageTicks(0);
            target.damage(amount * scale, shooter);
        } finally {
            applying.remove();
            if (!target.isDead()) target.setNoDamageTicks(old);
        }
        if (!hit.accepted) return Wire.READY;
        if (target.isDead() || target.getHealth() <= 0) {
            if (target.getWorld()==shooter.getWorld()) Progress.kill(shooter,kit,target);
            return Wire.KILL;
        }
        if (!melee && kit.fitted.contains("ammo_mod_i")) target.setFireTicks(Math.max(Loadout.ticks(kit.gun.igniteTime()),target.getFireTicks()));
        double push = melee ? kit.strike().knockback() : kit.value("knockback", kit.gun.impact());
        if (push > 0) target.setVelocity(target.getVelocity().add(direction.clone().multiply(push)));
        return head ? Wire.HEAD : Wire.HIT;
    }

    private static boolean owned(Location p) {
        int x = p.getBlockX() >> 4, z = p.getBlockZ() >> 4;
        return Bukkit.isOwnedByCurrentRegion(p.getWorld(), x, z) && p.getWorld().isChunkLoaded(x, z);
    }

    /** Check all crossed chunks before calling a world ray tracer that could load them. */
    private static boolean loaded(Location from, Location to) {
        if (!owned(from) || !owned(to)) return false;
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        int x = from.getBlockX() >> 4, z = from.getBlockZ() >> 4;
        int endX = to.getBlockX() >> 4, endZ = to.getBlockZ() >> 4;
        while (x != endX || z != endZ) {
            double tx = x == endX ? Double.POSITIVE_INFINITY : ((x + (dx > 0 ? 1 : 0)) * 16 - from.getX()) / dx;
            double tz = z == endZ ? Double.POSITIVE_INFINITY : ((z + (dz > 0 ? 1 : 0)) * 16 - from.getZ()) / dz;
            if (tx < tz) x += Integer.signum(endX - x);
            else z += Integer.signum(endZ - z);
            if (!Bukkit.isOwnedByCurrentRegion(from.getWorld(), x, z) || !from.getWorld().isChunkLoaded(x, z)) return false;
        }
        return true;
    }

    private RayTraceResult trace(Player player, Location from, Vector direction, double distance, Set<UUID> passed) {
        java.util.function.Predicate<Entity> entities = e -> (canHit(player,e) ||
                (e instanceof Minecart && Bukkit.isOwnedByCurrentRegion(e) && e.getPersistentDataContainer().has(Armory.ID)))
                && (passed == null || !passed.contains(e.getUniqueId()));
        return from.getWorld().rayTrace(from, direction, distance, FluidCollisionMode.NEVER, true, .025,
                entities, surfaces.filters() ? surfaces::solid : null);
    }

    int bash(Player shooter, Loadout kit) {
        var eye = shooter.getEyeLocation();
        var direction = eye.getDirection();
        var strike = kit.strike();
        double distance=kit.gun.reach()+strike.distance();
        double threshold=Math.cos(Math.toRadians(strike.degrees()*.5));
        int best=Wire.READY;
        for (var target : shooter.getWorld().getNearbyLivingEntities(eye,distance)) {
            if (!canHit(shooter,target)) continue;
            var center=target.getBoundingBox().getCenter().toLocation(eye.getWorld());
            double length=eye.distance(center);
            if (length>distance || length<.001 || !loaded(eye,center)) continue;
            Vector ray=center.toVector().subtract(eye.toVector()).normalize();
            if (direction.dot(ray)<threshold || eye.getWorld().rayTraceBlocks(eye,ray,length,FluidCollisionMode.NEVER,true)!=null) continue;
            int result=damage(shooter,target,kit,strike.damage(),false,ray,true);
            if (result!=Wire.READY) eye.getWorld().spawnParticle(Particle.CRIT,center,6,.08,.08,.08,.1);
            best=Math.max(best,result);
        }
        return best;
    }

    void fire(Player player, Loadout kit, boolean aiming, boolean prone, List<Bullet> queue, boolean attract, double heat) {
        var eye = player.getEyeLocation();
        var world = eye.getWorld();
        var direction = eye.getDirection();
        String pose = aiming ? "aim" : prone ? "lie" : player.isSneaking() ? "sneak"
                : player.isSprinting() || player.getVelocity().lengthSquared() > .035 ? "move" : "stand";
        String key = switch (pose) {
            case "stand", "move" -> "inaccuracy";
            default -> pose + "_inaccuracy";
        };
        double spread = Math.toRadians(Math.max(0, kit.value(key, kit.gun.spread().get(pose))*heat));
        var rng = ThreadLocalRandom.current();
        for (int i = 0; i < kit.pellets(); i++) {
            var vector = direction.clone().add(new Vector(rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian())
                    .multiply(.5 * spread)).normalize();
            queue.add(new Bullet(kit, eye, vector, i == 0));
        }
        String sound = kit.quiet() ? "quiet." : "fire.";
        float volume = Math.max(.2f, (50 + (kit.part("muzzle")==null ? 0 : kit.part("muzzle").silencing()))/16f);
        world.playSound(eye, "hotcocotacz:" + sound + kit.name, SoundCategory.PLAYERS, volume,
                (float)rng.nextDouble(.94, 1.06));
        var tip = eye.clone().add(direction.clone().multiply(1.15)).subtract(0, .14, 0);
        for (Player observer : player.getTrackedBy()) {
            if (observer == player || !Bukkit.isOwnedByCurrentRegion(observer)
                    || observer.getLocation().distanceSquared(eye) > 64*64) continue;
            if (!kit.quiet()) observer.spawnParticle(Particle.FLAME, tip, 2, .025, .02, .02, .01);
            if (smoke) observer.spawnParticle(Particle.SMOKE, tip, 2, .05, .04, .04, .012);
        }
        double impulse=kit.push(prone ? "crawl" : player.isSneaking() ? "sneak" : player.isOnGround() ? "ground" : "air");
        if (impulse>0) player.setVelocity(player.getVelocity().subtract(direction.multiply(impulse)));
        if (alert && attract && !kit.quiet()) {
            for (var mob : world.getNearbyLivingEntities(eye, 18)) {
                if (Bukkit.isOwnedByCurrentRegion(mob) && mob instanceof Monster m && m.getTarget() == null
                        && !m.isDead() && player.getGameMode() == GameMode.SURVIVAL) m.setTarget(player);
            }
        }
    }

    final class Bullet {
        private final Loadout kit;
        private final Location start;
        private Location cursor;
        private final Flight path;
        private Set<UUID> passed;
        private int remaining, fuse;
        private final boolean tracer;

        Bullet(Loadout kit, Location eye, Vector direction, boolean tracer) {
            this.kit = kit;
            this.start = this.cursor = eye;
            this.tracer = tracer;
            this.fuse = kit.fuseTicks();
            var gun = kit.gun;
            path = new Flight(direction.getX(), direction.getY(), direction.getZ(),
                    kit.projectileSpeed(speed), gun.gravity(), gun.drag(), gun.life());
            remaining = Math.max(1, (int) kit.value("pierce", gun.pierce()));
            if (kit.fitted.contains("ammo_mod_fmj") && remaining > 2) remaining += 2;
        }

        boolean advance(Player shooter, BiConsumer<Integer, LivingEntity> report) {
            if (start.getWorld() != shooter.getWorld()) return false;
            var world = start.getWorld();
            if (!owned(cursor)) return false;
            if (fuse-- == 0) {
                explode(shooter,cursor,report);
                return false;
            }
            boolean wet = cursor.getBlock().getType()==Material.WATER;
            if (wet && tracer) world.spawnParticle(Particle.BUBBLE,cursor,3,.01,.01,.01,0);
            path.step(wet);
            var end = start.clone().add(path.x(), path.y(), path.z());
            if (!loaded(cursor, end)) return false;
            var direction = new Vector(end.getX()-cursor.getX(),end.getY()-cursor.getY(),end.getZ()-cursor.getZ()).normalize();
            while (remaining > 0 && cursor.distanceSquared(end) > .00001) {
                var ray = trace(shooter, cursor, direction, cursor.distance(end), passed);
                if (ray == null) break;
                var point = ray.getHitPosition().toLocation(world);
                if (!(ray.getHitEntity() instanceof LivingEntity victim)) {
                    if (kit.explosive()) {
                        explode(shooter,point.subtract(direction.clone().multiply(.08)),report);
                        return false;
                    }
                    if (ray.getHitEntity() instanceof Minecart || ray.getHitBlock() != null && ray.getHitBlock().getType() == Material.TARGET) {
                        report.accept(Wire.HIT, null);
                        if (start.distance(point) >= 128) Progress.award(shooter, "target_hit");
                        shooter.sendActionBar(net.kyori.adventure.text.Component.text(String.format(Locale.ROOT, "靶距 %.1f m   单发 %.1f", start.distance(point), kit.damage(start.distance(point), false))));
                    }
                    if (ray.getHitBlock()!=null && tracer) surfaces.hit(shooter,ray.getHitBlock(),point,direction);
                    return false;
                }
                boolean head = Math.abs(point.getY() - victim.getEyeLocation().getY()) < Math.min(.28, victim.getHeight() * .2);
                int event = damage(shooter, victim, kit, kit.damage(start.distance(point), head), head, direction, false);
                if (event > 0) report.accept(event, victim);
                if (kit.explosive()) {
                    explode(shooter,point,report);
                    return false;
                }
                if (--remaining == 0 || event == 0) return false;
                if (passed == null) passed = new HashSet<>();
                passed.add(victim.getUniqueId());
                cursor = point;
            }
            cursor = end;
            if (tracer && kit.explosive()) world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, end, 1, 0, 0, 0, .005);
            if (tracer && kit.gun.tracer()>0 && ThreadLocalRandom.current().nextInt(kit.gun.tracer())==0)
                world.spawnParticle(Particle.END_ROD,end,1,0,0,0,0);
            return path.alive();
        }

        private void explode(Player shooter, Location center, BiConsumer<Integer, LivingEntity> report) {
            var world = center.getWorld();
            double radius = kit.gun.blast() == 0 ? 2 : kit.gun.blast();
            world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);
            world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, .9f, 1);
            for (var target : world.getNearbyLivingEntities(center, radius)) {
                if (!canHit(shooter, target)) continue;
                var point = target.getBoundingBox().getCenter().toLocation(world);
                double distance = center.distance(point);
                if (distance >= radius || !loaded(center, point)) continue;
                Vector dir = distance < .01 ? new Vector(0, 1, 0) : point.toVector().subtract(center.toVector()).normalize();
                if (world.rayTraceBlocks(center, dir, distance, FluidCollisionMode.NEVER, true) != null) continue;
                double power = kit.gun.power() == 0 ? kit.gun.damage() : kit.gun.power();
                int event = damage(shooter, target, kit, power * (1 - distance / radius), false, dir, false);
                if (event > 0) {
                    if (kit.gun.blastPush() && event!=Wire.KILL)
                        target.setVelocity(target.getVelocity().add(dir.multiply((1-distance/radius)*.9)));
                    report.accept(event,target);
                }
            }
        }
    }
}
