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
    private final double scale;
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
        if (target.isDead() || target.getHealth() <= 0) return Wire.KILL;
        if (!melee && kit.fitted.contains("ammo_mod_i")) target.setFireTicks(Math.max(60, target.getFireTicks()));
        double push = melee ? .4 : kit.value("knockback", kit.gun.impact());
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
        return from.getWorld().rayTrace(from, direction, distance, FluidCollisionMode.NEVER, true, .025,
                e -> (canHit(player, e) || (e instanceof Minecart && Bukkit.isOwnedByCurrentRegion(e)
                        && e.getPersistentDataContainer().has(Armory.ID))) && (passed == null || !passed.contains(e.getUniqueId())));
    }

    int bash(Player shooter, Loadout kit) {
        var eye = shooter.getEyeLocation();
        var direction = eye.getDirection();
        var muzzle = kit.part("muzzle");
        double blade = muzzle == null ? 0 : muzzle.blade();
        double distance = kit.gun.reach() + (blade > 0 ? 2 : 1.25);
        if (!loaded(eye, eye.clone().add(direction.clone().multiply(distance)))) return Wire.READY;
        var hit = trace(shooter, eye, direction, distance, null);
        if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target)) return Wire.READY;
        return damage(shooter, target, kit, blade > 0 ? blade : kit.gun.melee(), false, direction, true);
    }

    void fire(Player player, Loadout kit, boolean aiming, boolean prone, List<Bullet> queue, boolean attract) {
        var eye = player.getEyeLocation();
        var world = eye.getWorld();
        var direction = eye.getDirection();
        String pose = aiming ? "aim" : prone ? "lie" : player.isSneaking() ? "sneak"
                : player.isSprinting() || player.getVelocity().lengthSquared() > .035 ? "move" : "stand";
        String key = switch (pose) {
            case "stand", "move" -> "inaccuracy";
            default -> pose + "_inaccuracy";
        };
        double spread = Math.toRadians(Math.max(0, kit.value(key, kit.gun.spread().get(pose))));
        var rng = ThreadLocalRandom.current();
        for (int i = 0; i < kit.pellets(); i++) {
            var vector = direction.clone().add(new Vector(rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian())
                    .multiply(.5 * spread)).normalize();
            queue.add(new Bullet(kit, eye, vector, i == 0));
        }
        String sound = kit.quiet() ? "quiet." : "fire.";
        world.playSound(eye, "hotcocotacz:" + sound + kit.name, SoundCategory.PLAYERS, kit.quiet() ? .8f : 2.5f,
                (float)rng.nextDouble(.94, 1.06));
        var tip = eye.clone().add(direction.clone().multiply(1.15)).subtract(0, .14, 0);
        for (Player observer : player.getTrackedBy()) {
            if (observer == player || !Bukkit.isOwnedByCurrentRegion(observer)
                    || observer.getLocation().distanceSquared(eye) > 64*64) continue;
            if (!kit.quiet()) observer.spawnParticle(Particle.FLAME, tip, 2, .025, .02, .02, .01);
            observer.spawnParticle(Particle.SMOKE, tip, 2, .05, .04, .04, .012);
        }
        if (kit.fitted.contains("ammo_mod_overpressure_recoil"))
            player.setVelocity(player.getVelocity().subtract(direction.multiply(.28)));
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
        private int remaining;
        private final boolean tracer;

        Bullet(Loadout kit, Location eye, Vector direction, boolean tracer) {
            this.kit = kit;
            this.start = this.cursor = eye;
            this.tracer = tracer;
            var gun = kit.gun;
            path = new Flight(direction.getX(), direction.getY(), direction.getZ(),
                    kit.value("ammo_speed", gun.speed()), gun.gravity(), gun.drag(), gun.life());
            remaining = Math.max(1, (int) kit.value("pierce", gun.pierce()));
            if (kit.fitted.contains("ammo_mod_fmj") && remaining > 2) remaining += 2;
        }

        boolean advance(Player shooter, BiConsumer<Integer, LivingEntity> report) {
            if (start.getWorld() != shooter.getWorld()) return false;
            var world = start.getWorld();
            if (!owned(cursor)) return false;
            path.step(cursor.getBlock().getType() == Material.WATER);
            var end = start.clone().add(path.x(), path.y(), path.z());
            if (!loaded(cursor, end)) return false;
            var direction = end.toVector().subtract(cursor.toVector()).normalize();
            while (remaining > 0 && cursor.distanceSquared(end) > .00001) {
                var ray = trace(shooter, cursor, direction, cursor.distance(end), passed);
                if (ray == null) break;
                var point = ray.getHitPosition().toLocation(world);
                if (kit.gun.blast() > 0 || kit.fitted.contains("ammo_mod_he")) {
                    explode(shooter, point.subtract(direction.clone().multiply(.08)), report);
                    return false;
                }
                if (!(ray.getHitEntity() instanceof LivingEntity victim)) {
                    if (ray.getHitEntity() instanceof Minecart || ray.getHitBlock() != null && ray.getHitBlock().getType() == Material.TARGET) {
                        report.accept(Wire.HIT, null);
                        if (start.distance(point) >= 128) Progress.award(shooter, "target_hit");
                        shooter.sendActionBar(net.kyori.adventure.text.Component.text(String.format(Locale.ROOT, "靶距 %.1f m   单发 %.1f", start.distance(point), kit.damage(start.distance(point), false))));
                    }
                    world.spawnParticle(Particle.CRIT, point, 3, .035, .035, .035, .04);
                    return false;
                }
                boolean head = Math.abs(point.getY() - victim.getEyeLocation().getY()) < Math.min(.28, victim.getHeight() * .2);
                int event = damage(shooter, victim, kit, kit.damage(start.distance(point), head), head, direction, false);
                if (event > 0) report.accept(event, victim);
                if (--remaining == 0 || event == 0) return false;
                if (passed == null) passed = new HashSet<>();
                passed.add(victim.getUniqueId());
                cursor = point;
            }
            cursor = end;
            if (tracer && kit.gun.blast() > 0) world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, end, 1, 0, 0, 0, .005);
            if (!path.alive() && kit.gun.blast() > 0) explode(shooter, end, report);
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
                if (event > 0) report.accept(event, target);
            }
        }
    }
}
