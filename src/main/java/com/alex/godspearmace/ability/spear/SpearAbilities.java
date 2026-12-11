package com.alex.godspearmace.ability.spear;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.File;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class SpearAbilities {
    private final GodSpearMacePlugin plugin;
    private final Map<UUID, Integer> levels = new HashMap<>();
    private final Map<Location, ShadowCell> shadowCells = new HashMap<>();
    private final Map<String, Integer> shadowChunkLeases = new HashMap<>();
    private final Map<UUID, Set<Location>> shadowByOwner = new HashMap<>();
    private final Map<UUID, BukkitTask> shadowTasks = new HashMap<>();
    private final Map<UUID, ShowerState> showersByOwner = new HashMap<>();
    private final Map<UUID, OwnedSlowness> ownedSlowness = new HashMap<>();
    private final Map<UUID, Map<UUID, ShadowEffectState>> shadowEffectsByOwner = new HashMap<>();

    private static final class OwnedSlowness {
        final UUID owner;
        final int amplifier;
        final int durationTicks;
        final PotionEffect previous;
        final long startedAtMillis;
        OwnedSlowness(UUID owner, int amplifier, int durationTicks, PotionEffect previous) {
            this.owner=owner; this.amplifier=amplifier; this.durationTicks=durationTicks;
            this.previous=previous; this.startedAtMillis=System.currentTimeMillis();
        }
    }
    private static final class FallingSpear {
        final UUID displayId;
        final UUID targetId;
        Location location;
        BoundingBox lastTargetBox;
        double targetHeightOffset;
        FallingSpear(UUID displayId, Location location, UUID targetId,
                     BoundingBox lastTargetBox, double targetHeightOffset) {
            this.displayId=displayId;
            this.location=location.clone();
            this.targetId=targetId;
            this.lastTargetBox=lastTargetBox == null ? null : lastTargetBox.clone();
            this.targetHeightOffset=targetHeightOffset;
        }
    }
    private static final class ShowerState {
        final UUID owner;
        final World world;
        final Location center;
        final double radius;
        final int durationTicks;
        final int spearCount;
        final List<UUID> assignedTargets = new ArrayList<>();
        final List<FallingSpear> falling = new ArrayList<>();
        final Set<UUID> damagedTargets = new HashSet<>();
        final Set<UUID> slowedTargets = new HashSet<>();
        UUID mainDisplayId;
        Location mainLanding;
        boolean mainLanded;
        boolean returning;
        int returnTick;
        ItemStack originalWeapon;
        boolean weaponRestored;
        BukkitTask task;
        int tick;
        int nextSpear;
        boolean areaEnded;
        ShowerState(Player owner, Location center, double radius, int durationTicks, int spearCount) {
            this.owner=owner.getUniqueId(); this.world=center.getWorld(); this.center=center.clone();
            this.radius=radius; this.durationTicks=durationTicks; this.spearCount=spearCount;
        }
    }
    private static final class ShadowCell {
        final BlockData original; int leases; boolean restoreAllowed=true;
        ShadowCell(BlockData original) { this.original=original; this.leases=1; }
    }
    private static final class ShadowEffectState {
        final Map<PotionEffectType, Long> expiries = new HashMap<>();
        final Map<PotionEffectType, Integer> amplifiers = new HashMap<>();
    }

    public SpearAbilities(GodSpearMacePlugin plugin) { this.plugin=plugin; load(); }
    private void load() {
        var file = new org.bukkit.configuration.file.YamlConfiguration();
        try { file.load(new File(plugin.getDataFolder(), "lunge-progress.yml")); for (String key : file.getKeys(false)) levels.put(UUID.fromString(key), file.getInt(key)); }
        catch (Exception ignored) { }
    }
    public void save() {
        var file = new org.bukkit.configuration.file.YamlConfiguration();
        levels.forEach((id, level) -> file.set(id.toString(), level));
        try { file.save(new File(plugin.getDataFolder(), "lunge-progress.yml")); }
        catch (Exception ex) { plugin.getLogger().warning("Could not save lunge progress: " + ex.getMessage()); }
    }
    public int level(Player player) { return levels.getOrDefault(player.getUniqueId(), 0); }
    public boolean hasEscrowedWeapon(UUID owner, String identity) {
        ShowerState state = showersByOwner.get(owner);
        return state != null && state.originalWeapon != null
                && identity.equals(plugin.getWeapons().identity(state.originalWeapon));
    }

    public void lunge(Player player) {
        if (!plugin.spearEnabled("lunge")) return;
        int level = level(player);
        double power = plugin.getConfig().getDouble("spear.lunge-base-power", 1.25) + level * plugin.getConfig().getDouble("spear.lunge-power-per-level", .12);
        double range = plugin.getConfig().getDouble("spear.lunge-base-range", 4.0) + level * plugin.getConfig().getDouble("spear.lunge-range-per-level", .5);
        Vector velocity = player.getLocation().getDirection().normalize().multiply(Math.min(3.5, power * range / 4.0));
        velocity.setY(Math.max(.18, velocity.getY() + .15));
        player.setVelocity(velocity);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 18, .35, .3, .35, .05);
    }

    /** Two consecutive dash impulses are the requested Double Lunge. */
    public void dash(Player player) {
        if (!plugin.spearEnabled("thunder-dash")) return;
        if (!plugin.getCooldowns().ready(player.getUniqueId(), "spear_dash")) {
            player.sendMessage("§cDash cooldown: " + plugin.getCooldowns().remaining(player.getUniqueId(), "spear_dash") + "s"); return;
        }
        plugin.getCooldowns().set(player.getUniqueId(), "spear_dash", plugin.getConfig().getLong("spear.dash-cooldown-seconds", 3));
        Vector direction = player.getLocation().getDirection().normalize();
        Vector first = direction.clone().multiply(plugin.getConfig().getDouble("spear.dash-first-power", 2.3));
        first.setY(Math.max(.2, first.getY()+plugin.getConfig().getDouble("spear.dash-first-y-boost", .2)));
        player.setVelocity(first);
        player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, player.getLocation(), 8, .5, .5, .5, .1);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || player.isDead()
                    || (!plugin.getWeapons().isSpear(player.getInventory().getItemInMainHand())
                    && !plugin.getWeapons().isSpear(player.getInventory().getItemInOffHand()))) return;
            Vector second = direction.clone().multiply(plugin.getConfig().getDouble("spear.dash-second-power", 1.8));
            second.setY(Math.max(.15, second.getY()+plugin.getConfig().getDouble("spear.dash-second-y-boost", .1)));
            player.setVelocity(second);
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 14, .4, .4, .4, .06);
        }, 2L);
    }

    /** Shift + left-click GOD SPEAR ability: central spear, surrounding shower and flame ring. */
    public void spearShower(Player player) {
        if (!plugin.spearEnabled("spear-shower")) return;
        UUID ownerId = player.getUniqueId();
        if (showersByOwner.containsKey(ownerId)) return;
        String cooldownKey = "spear_shower";
        if (!plugin.getCooldowns().ready(ownerId, cooldownKey)) {
            player.sendMessage("§cSpear Shower cooldown: " + plugin.getCooldowns().remaining(ownerId, cooldownKey) + "s");
            return;
        }
        double radius = Math.max(1.0, plugin.getConfig().getDouble("spear.shower-radius", 10.0));
        int count = Math.max(1, Math.min(64, plugin.getConfig().getInt("spear.shower-spear-count", 12)));
        int duration = Math.max(1, Math.min(30, plugin.getConfig().getInt("spear.shower-duration-seconds", 3))) * 20;
        Location center = player.getLocation().clone();
        List<LivingEntity> eligibleTargets = plugin.getProtection().nearby(player, radius).stream()
                .filter(target -> target.getWorld() == center.getWorld()
                        && target.getLocation().distanceSquared(center) <= radius * radius).toList();
        count = eligibleTargets.size() > 10 ? 30 : 15;
        ShowerState state = new ShowerState(player, center, radius, duration, count);
        for (LivingEntity target : eligibleTargets) state.assignedTargets.add(target.getUniqueId());
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!plugin.getWeapons().isSpear(held)) return;
        state.originalWeapon = held.clone();
        player.getInventory().setItemInMainHand(null);
        showersByOwner.put(ownerId, state);
        spawnMainSpear(state);
        plugin.getCooldowns().set(ownerId, cooldownKey, Math.max(0, plugin.getConfig().getLong("spear.shower-cooldown-seconds", 30)));
        playConfiguredSound(center, "spear.shower-start-sound", "ENTITY_BLAZE_SHOOT", .8f, 1.15f);
        state.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tickShower(state), 1L, 1L);
    }

    private void tickShower(ShowerState state) {
        Player owner = Bukkit.getPlayer(state.owner);
        if (owner == null || !owner.isOnline() || owner.isDead() || owner.getWorld() != state.world
                || showersByOwner.get(state.owner) != state) {
            finishShower(state);
            return;
        }
        state.tick++;
        if (state.tick <= state.durationTicks) {
            if (plugin.getConfig().getBoolean("spear.shower-boundary-enabled", true) && state.tick % 2 == 0)
                renderFlameCircle(state);
            updateShowerSlowness(state);
        } else if (!state.areaEnded) {
            state.areaEnded = true;
            for (UUID targetId : new HashSet<>(state.slowedTargets)) removeOwnedSlowness(state, targetId);
            beginMainSpearReturn(state);
        }
        advanceMainSpear(state, owner);
        int launchInterval = Math.max(1, state.durationTicks / state.spearCount);
        while (state.nextSpear < state.spearCount && state.tick <= state.durationTicks
                && state.tick >= state.nextSpear * launchInterval + 1) {
            spawnFallingSpear(state);
            state.nextSpear++;
        }
        advanceFallingSpears(state, owner);
        if (state.tick >= state.durationTicks && state.falling.isEmpty()
                && (state.mainDisplayId == null || state.returning && state.returnTick >= returnDurationTicks()))
            finishShower(state);
    }

    private int returnDurationTicks() {
        return Math.max(4, Math.min(40, plugin.getConfig().getInt("spear.shower-return-duration-ticks", 12)));
    }

    /** Spawn the oversized centrepiece at the exact X/Z centre of the selected area. */
    private void spawnMainSpear(ShowerState state) {
        Location ground = safeGround(state.world, state.center.getX(), state.center.getZ(), state.center.getBlockY());
        if (ground == null) ground = state.center.clone();
        state.mainLanding = ground.clone();
        double height = Math.max(4.0, Math.min(48.0, plugin.getConfig().getDouble("spear.shower-spawn-height", 14.0)));
        Location spawn = ground.clone().add(0, height, 0);
        ItemDisplay display = state.world.spawn(spawn, ItemDisplay.class, entity -> {
            entity.setItemStack(plugin.getWeapons().createSpear());
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setSilent(true);
            entity.setPersistent(false);
            entity.setInterpolationDelay(0);
            entity.setInterpolationDuration(2);
            entity.setTeleportDuration(2);
        });
        state.mainDisplayId = display.getUniqueId();
        setMainSpearPose(display, true);
    }

    private void setMainSpearPose(ItemDisplay display, boolean tipDown) {
        Quaternionf orientation = tipDown
                ? new Quaternionf().rotationTo(0, 1, 0, 0, -1, 0)
                : new Quaternionf();
        display.setTransformation(new Transformation(new Vector3f(0, 0, 0), orientation,
                new Vector3f((float)plugin.getConfig().getDouble("spear.shower-main-spear-scale", 3.0),
                        (float)plugin.getConfig().getDouble("spear.shower-main-spear-scale", 3.0),
                        (float)plugin.getConfig().getDouble("spear.shower-main-spear-scale", 3.0)),
                new Quaternionf()));
    }

    private void beginMainSpearReturn(ShowerState state) {
        if (state.returning || state.mainDisplayId == null) return;
        state.returning = true;
        state.returnTick = 0;
    }

    private void advanceMainSpear(ShowerState state, Player owner) {
        if (state.mainDisplayId == null) return;
        Entity entity = Bukkit.getEntity(state.mainDisplayId);
        if (!(entity instanceof ItemDisplay display) || !display.isValid()) {
            state.mainDisplayId = null;
            return;
        }
        if (!state.returning) {
            if (state.mainLanded) return;
            double speed = Math.max(.1, Math.min(4.0, plugin.getConfig().getDouble("spear.shower-falling-speed", .9)));
            Location next = display.getLocation().clone().subtract(0, speed, 0);
            if (next.getY() <= state.mainLanding.getY()) {
                display.teleport(state.mainLanding);
                state.mainLanded = true;
                impactShowerSpear(state, state.mainLanding.clone());
            } else {
                display.teleport(next);
            }
            return;
        }
        int total = returnDurationTicks();
        state.returnTick++;
        Location from = state.mainLanding.clone();
        Location to = owner.getLocation().clone().add(0, Math.max(1.0, owner.getEyeHeight() * .65), 0);
        double progress = Math.min(1.0, (double)state.returnTick / total);
        Location current = from.clone().add(to.clone().subtract(from).multiply(progress));
        display.teleport(current);
        setMainSpearPose(display, false);
        if (state.returnTick >= total) {
            display.remove();
            state.mainDisplayId = null;
            restoreOriginalWeapon(state, owner);
        }
    }

    /** The weapon is escrowed only during the animation and returned once, without recreating its metadata. */
    private void restoreOriginalWeapon(ShowerState state, Player owner) {
        if (state.weaponRestored || state.originalWeapon == null) return;
        state.weaponRestored = true;
        ItemStack original = state.originalWeapon.clone();
        state.originalWeapon = null;
        Map<Integer, ItemStack> overflow = owner.getInventory().addItem(original);
        for (ItemStack leftover : overflow.values()) owner.getWorld().dropItemNaturally(owner.getLocation(), leftover);
    }

    private void renderFlameCircle(ShowerState state) {
        int points = Math.max(48, Math.min(360, plugin.getConfig().getInt("spear.shower-boundary-points", 180)));
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i) / points;
            double x = state.center.getX() + Math.cos(angle) * state.radius;
            double z = state.center.getZ() + Math.sin(angle) * state.radius;
            Location ground = safeGround(state.world, x, z, state.center.getBlockY());
            if (ground == null) continue;
            state.world.spawnParticle(Particle.FLAME, ground, 1, .025, .025, .025, .002);
        }
    }

    /** Finds a solid, non-liquid surface with two clear blocks above; never edits blocks. */
    private Location safeGround(World world, double x, double z, int aroundY) {
        int bx = (int)Math.floor(x), bz = (int)Math.floor(z);
        if (!world.isChunkLoaded(bx >> 4, bz >> 4)) return null;
        int top = Math.min(world.getMaxHeight() - 3, aroundY + 12);
        int bottom = Math.max(world.getMinHeight(), aroundY - 20);
        for (int y = top; y >= bottom; y--) {
            Block ground = world.getBlockAt(bx, y, bz);
            if (!ground.getType().isSolid() || ground.isLiquid()) continue;
            Block feet = world.getBlockAt(bx, y + 1, bz);
            Block head = world.getBlockAt(bx, y + 2, bz);
            if (feet.isPassable() && head.isPassable() && !feet.isLiquid() && !head.isLiquid())
                return new Location(world, x, y + 1.02, z);
        }
        return null;
    }

    private void spawnFallingSpear(ShowerState state) {
        UUID assignedTarget = state.nextSpear < state.assignedTargets.size()
                ? state.assignedTargets.get(state.nextSpear) : null;
        LivingEntity assigned = null;
        BoundingBox initialTargetBox = null;
        Location spawn;
        double height = Math.max(4.0, Math.min(48.0,
                plugin.getConfig().getDouble("spear.shower-spawn-height", 14.0)));

        if (assignedTarget != null) {
            Entity targetEntity = Bukkit.getEntity(assignedTarget);
            Player owner = Bukkit.getPlayer(state.owner);
            if (!(targetEntity instanceof LivingEntity target) || !target.isValid() || target.isDead()
                    || target.getWorld() != state.world || owner == null
                    || !plugin.getProtection().canTarget(owner, target)) {
                plugin.getLogger().fine("SPEAR SHOWER assigned target became unavailable: " + assignedTarget);
                return;
            }
            assigned = target;
            initialTargetBox = target.getBoundingBox().clone();
            spawn = new Location(state.world, initialTargetBox.getCenterX(),
                    initialTargetBox.getMaxY() + height, initialTargetBox.getCenterZ());
        } else {
            Location landing = null;
            // Random positions are reserved only for unassigned bonus spears.
            for (int attempt = 0; attempt < 16 && landing == null; attempt++) {
                double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
                double distance = Math.sqrt(ThreadLocalRandom.current().nextDouble()) * state.radius * .94;
                double x = state.center.getX() + Math.cos(angle) * distance;
                double z = state.center.getZ() + Math.sin(angle) * distance;
                landing = safeGround(state.world, x, z, state.center.getBlockY());
            }
            // If the sampled columns are obstructed or unloaded, keep the bonus
            // spear inside the configured area by launching above the area centre.
            if (landing == null) landing = state.center.clone();
            spawn = landing.clone().add(0, height, 0);
        }

        ItemStack visualItem = plugin.getWeapons().createSpear();
        ItemDisplay display = state.world.spawn(spawn, ItemDisplay.class, entity -> {
            entity.setItemStack(visualItem);
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setSilent(true);
            entity.setPersistent(false);
            entity.setInterpolationDelay(0);
            entity.setInterpolationDuration(1);
            entity.setTeleportDuration(1);
        });
        setFallingSpearPose(display, 0);
        state.falling.add(new FallingSpear(display.getUniqueId(), spawn, assignedTarget,
                initialTargetBox, assigned == null ? 0.0 : height));
    }

    /** GOD SPEAR model local +Y points down for every falling spear. */
    private void setFallingSpearPose(ItemDisplay display, double roll) {
        Quaternionf down = new Quaternionf().rotationTo(0, 1, 0, 0, -1, 0);
        Quaternionf spin = new Quaternionf().fromAxisAngleRad(0, 1, 0, (float)roll);
        down.mul(spin);
        display.setTransformation(new Transformation(new Vector3f(0, 0, 0), down,
                new Vector3f(1.15f, 1.15f, 1.15f), new Quaternionf()));
    }

    /**
     * Advances every spear along its complete tick-to-tick segment. Assigned spears
     * follow the target's current bounding box and test a swept box (previous + current
     * target bounds), so target motion between server ticks cannot make the spear miss.
     * Target collision is resolved before a later block impact on the same segment.
     */
    private void advanceFallingSpears(ShowerState state, Player owner) {
        double speed = Math.max(.1, Math.min(4.0,
                plugin.getConfig().getDouble("spear.shower-falling-speed", .9)));
        double damage = Math.max(0, plugin.getConfig().getDouble("spear.shower-damage", 8.0));

        for (Iterator<FallingSpear> iterator = state.falling.iterator(); iterator.hasNext();) {
            FallingSpear spear = iterator.next();
            Entity entity = Bukkit.getEntity(spear.displayId);
            if (!(entity instanceof ItemDisplay display) || !display.isValid()) {
                iterator.remove();
                continue;
            }

            Location previous = display.getLocation().clone();
            Location next = previous.clone().subtract(0, speed, 0);
            LivingEntity assignedTarget = null;
            BoundingBox sweptTargetBox = null;

            if (spear.targetId != null) {
                Entity tracked = Bukkit.getEntity(spear.targetId);
                if (!(tracked instanceof LivingEntity target) || !target.isValid() || target.isDead()
                        || target.getWorld() != state.world || !plugin.getProtection().canTarget(owner, target)) {
                    display.remove();
                    iterator.remove();
                    continue;
                }
                assignedTarget = target;
                BoundingBox currentBox = target.getBoundingBox().clone();
                if (spear.lastTargetBox == null) spear.lastTargetBox = currentBox.clone();
                // Include both the previous and current hitboxes; the union is the
                // swept volume occupied by a moving target during this server tick.
                sweptTargetBox = spear.lastTargetBox.clone().union(currentBox).expand(.35);
                spear.targetHeightOffset -= speed;
                next = new Location(state.world, currentBox.getCenterX(),
                        currentBox.getMaxY() + spear.targetHeightOffset, currentBox.getCenterZ());
                spear.lastTargetBox = currentBox;
            }

            Vector startVector = previous.toVector();
            Vector endVector = next.toVector();
            Vector movement = endVector.clone().subtract(startVector);
            double movementLength = movement.length();
            double blockDistance = Double.POSITIVE_INFINITY;
            if (movementLength > 1.0E-7) {
                RayTraceResult blockHit = state.world.rayTraceBlocks(previous, movement.clone().normalize(),
                        movementLength, FluidCollisionMode.NEVER, true);
                if (blockHit != null) blockDistance = startVector.distance(blockHit.getHitPosition());
            }

            LivingEntity hitTarget = null;
            double targetDistance = Double.POSITIVE_INFINITY;
            if (assignedTarget != null) {
                targetDistance = segmentHitDistance(sweptTargetBox, startVector, endVector);
                // Infinity must never count as a collision: otherwise a missed
                // target and a clear block ray both compare as Infinity <= Infinity.
                if (SpearCollision.targetBeforeBlock(targetDistance, blockDistance)) hitTarget = assignedTarget;
            } else {
                BoundingBox broadPhase = new BoundingBox(
                        Math.min(startVector.getX(), endVector.getX()) - .75,
                        Math.min(startVector.getY(), endVector.getY()) - .75,
                        Math.min(startVector.getZ(), endVector.getZ()) - .75,
                        Math.max(startVector.getX(), endVector.getX()) + .75,
                        Math.max(startVector.getY(), endVector.getY()) + .75,
                        Math.max(startVector.getZ(), endVector.getZ()) + .75);
                for (Entity candidate : state.world.getNearbyEntities(broadPhase)) {
                    if (!(candidate instanceof LivingEntity target) || target == owner
                            || !target.isValid() || target.isDead()
                            || state.assignedTargets.contains(target.getUniqueId())
                            || state.damagedTargets.contains(target.getUniqueId())
                            || target.getLocation().distanceSquared(state.center) > state.radius * state.radius
                            || !plugin.getProtection().canTarget(owner, target)) continue;
                    double candidateDistance = segmentHitDistance(target.getBoundingBox().clone().expand(.35),
                            startVector, endVector);
                    if (candidateDistance < targetDistance && candidateDistance <= blockDistance + 0.015) {
                        targetDistance = candidateDistance;
                        hitTarget = target;
                    }
                }
            }

            if (hitTarget != null) {
                UUID targetId = hitTarget.getUniqueId();
                boolean damageRegistered = state.damagedTargets.add(targetId)
                        && hitTarget.isValid() && !hitTarget.isDead()
                        && hitTarget.getWorld() == state.world
                        && plugin.getProtection().canTarget(owner, hitTarget)
                        && plugin.getMaceAbilities().applyAbilityDamage(owner, hitTarget, damage);
                if (damageRegistered) {
                    Location hit = hitTarget.getLocation().clone().add(0,
                            Math.max(.5, hitTarget.getHeight() * .55), 0);
                    impactShowerSpear(state, hit);
                } else {
                    plugin.getLogger().fine("SPEAR SHOWER collision did not register damage for " + targetId
                            + " (cancelled, shielded, protected, or no health/absorption change).");
                }
                display.remove();
                iterator.remove();
                continue;
            }

            if (blockDistance < Double.POSITIVE_INFINITY) {
                Vector impact = startVector.clone().add(movement.clone().normalize().multiply(blockDistance));
                impactShowerSpear(state, new Location(state.world, impact.getX(), impact.getY(), impact.getZ()));
                display.remove();
                iterator.remove();
                continue;
            }

            display.teleport(next);
            spear.location = next.clone();
            setFallingSpearPose(display, state.tick * .16 + state.nextSpear * .37);
        }
    }

    /**
     * Exact slab intersection for the complete spear movement segment and an AABB.
     * Unlike a point-nearby scan, this detects thin/fast crossings between server ticks.
     * Returns distance from segment start to first intersection, or infinity on a miss.
     */
    private double segmentHitDistance(BoundingBox box, Vector start, Vector end) {
        return SpearCollision.segmentAabbEntryDistance(box, start, end);
    }

    private void impactShowerSpear(ShowerState state, Location at) {
        if (at.getWorld() == null) return;
        if (plugin.getConfig().getBoolean("spear.shower-impact-particles", true)) {
            at.getWorld().spawnParticle(Particle.FLAME, at, 18, .25, .18, .25, .035);
            at.getWorld().spawnParticle(Particle.LAVA, at, 3, .18, .12, .18, 0);
            at.getWorld().spawnParticle(Particle.CRIT, at, 10, .2, .2, .2, .12);
        }
        playConfiguredSound(at, "spear.shower-impact-sound", "ENTITY_BLAZE_HURT", .7f, 1.4f);
    }

    private void updateShowerSlowness(ShowerState state) {
        int amplifier = Math.max(0, Math.min(10, plugin.getConfig().getInt("spear.shower-slowness-level", 2) - 1));
        int duration = Math.max(1, plugin.getConfig().getInt("spear.shower-slowness-duration-seconds", 3)) * 20;
        Set<UUID> insideNow = new HashSet<>();
        double verticalRange = Math.max(2.0, plugin.getConfig().getDouble("spear.shower-slowness-vertical-range", 5.0));
        for (Entity entity : state.world.getNearbyEntities(state.center, state.radius, verticalRange, state.radius)) {
            if (!(entity instanceof LivingEntity living) || !living.isValid() || living.isDead()
                    || !plugin.getProtection().canTarget(Bukkit.getPlayer(state.owner), living)) continue;
            double dx = living.getLocation().getX() - state.center.getX();
            double dz = living.getLocation().getZ() - state.center.getZ();
            if (dx * dx + dz * dz > state.radius * state.radius) continue;
            UUID targetId = living.getUniqueId();
            insideNow.add(targetId);
            OwnedSlowness owned = ownedSlowness.get(targetId);
            PotionEffect current = living.getPotionEffect(PotionEffectType.SLOWNESS);
            if (owned != null && !owned.owner.equals(state.owner)) continue;
            if (owned != null) {
                if (current != null && current.getAmplifier() == owned.amplifier
                        && current.getDuration() <= owned.durationTicks + 1) {
                    living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, duration,
                            amplifier, true, false, true), true);
                    continue;
                }
                ownedSlowness.remove(targetId);
                state.slowedTargets.remove(targetId);
                continue;
            }
            // Do not replace an equal or stronger existing Slowness effect.
            if (current != null && current.getAmplifier() >= amplifier) continue;
            PotionEffect effect = new PotionEffect(PotionEffectType.SLOWNESS, duration, amplifier, true, false, true);
            if (living.addPotionEffect(effect, true)) {
                ownedSlowness.put(targetId, new OwnedSlowness(state.owner, amplifier, duration, current));
                state.slowedTargets.add(targetId);
            }
        }
        for (UUID targetId : new HashSet<>(state.slowedTargets)) {
            if (insideNow.contains(targetId)) continue;
            removeOwnedSlowness(state, targetId);
        }
    }

    private void removeOwnedSlowness(ShowerState state, UUID targetId) {
        OwnedSlowness owned = ownedSlowness.get(targetId);
        if (owned == null || !owned.owner.equals(state.owner)) return;
        Entity entity = Bukkit.getEntity(targetId);
        if (entity instanceof LivingEntity living) {
            PotionEffect current = living.getPotionEffect(PotionEffectType.SLOWNESS);
            if (current != null && current.getAmplifier() == owned.amplifier
                    && current.getDuration() <= owned.durationTicks + 1) {
                living.removePotionEffect(PotionEffectType.SLOWNESS);
                if (owned.previous != null) {
                    long elapsedTicks = Math.max(0, (System.currentTimeMillis() - owned.startedAtMillis) / 50L);
                    int remaining = (int)Math.max(0, owned.previous.getDuration() - elapsedTicks);
                    if (remaining > 0) living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                            remaining, owned.previous.getAmplifier(), owned.previous.isAmbient(),
                            owned.previous.hasParticles(), owned.previous.hasIcon()), true);
                }
            }
        }
        ownedSlowness.remove(targetId);
        state.slowedTargets.remove(targetId);
    }

    private void finishShower(ShowerState state) {
        if (state.task != null) state.task.cancel();
        for (FallingSpear spear : state.falling) {
            Entity entity = Bukkit.getEntity(spear.displayId);
            if (entity != null) entity.remove();
        }
        state.falling.clear();
        if (state.mainDisplayId != null) {
            Entity main = Bukkit.getEntity(state.mainDisplayId);
            if (main != null) main.remove();
            state.mainDisplayId = null;
        }
        Player owner = Bukkit.getPlayer(state.owner);
        if (owner != null && owner.isOnline()) {
            restoreOriginalWeapon(state, owner);
        } else if (!state.weaponRestored && state.originalWeapon != null) {
            // Never lose the escrowed real weapon if its wielder disconnects mid-animation.
            ItemStack recovered = state.originalWeapon.clone();
            state.originalWeapon = null;
            state.weaponRestored = true;
            if (state.world != null) state.world.dropItemNaturally(state.center, recovered);
        }
        for (UUID targetId : new HashSet<>(state.slowedTargets)) removeOwnedSlowness(state, targetId);
        showersByOwner.remove(state.owner, state);
    }

    private void playConfiguredSound(Location at, String path, String fallback, float volume, float pitch) {
        try {
            Sound sound = Sound.valueOf(plugin.getConfig().getString(path, fallback).toUpperCase(Locale.ROOT));
            at.getWorld().playSound(at, sound,
                    (float)plugin.getConfig().getDouble(path + "-volume", volume),
                    (float)plugin.getConfig().getDouble(path + "-pitch", pitch));
        } catch (IllegalArgumentException ignored) { }
    }

    public void shadow(Player player) {
        if (!plugin.spearEnabled("shadow")) return;
        double cost = plugin.getConfig().getDouble("spear.shadow-health-cost", 12);
        if (player.getHealth() <= cost) { player.sendMessage("§cShadow cancelled: health payment would be fatal."); return; }
        if (!plugin.getCooldowns().ready(player.getUniqueId(), "spear_shadow")) { player.sendMessage("§cShadow cooldown: " + plugin.getCooldowns().remaining(player.getUniqueId(), "spear_shadow") + "s"); return; }
        player.setHealth(player.getHealth()-cost);
        plugin.getCooldowns().set(player.getUniqueId(), "spear_shadow", plugin.getConfig().getLong("spear.shadow-cooldown-seconds", 30));
        double radius = plugin.getConfig().getDouble("spear.shadow-radius", 12);
        int durationTicks = plugin.getConfig().getInt("spear.shadow-duration-seconds", 19)*20;
        for (LivingEntity entity : plugin.getProtection().nearby(player, radius)) {
            applyShadowEffect(player.getUniqueId(), entity, PotionEffectType.BLINDNESS, durationTicks);
            applyShadowEffect(player.getUniqueId(), entity, PotionEffectType.NAUSEA, durationTicks);
        }
        Set<Location> leased = new HashSet<>();
        Location center = player.getLocation();
        int r = (int) Math.ceil(radius);
        int depth = Math.max(1, Math.min(8, plugin.getConfig().getInt("spear.shadow-ground-search-depth", 3)));
        double clearance = Math.max(1.0, plugin.getConfig().getDouble("spear.shadow-minimum-player-clearance", 2.5));
        int corridor = Math.max(1, Math.min(4, plugin.getConfig().getInt("spear.shadow-escape-corridor-width", 2)));
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double horizontal = Math.sqrt(x * x + z * z);
            if (horizontal > radius || horizontal < clearance) continue;
            // Keep four open radial corridors so affected players always have an escape route.
            if ((Math.abs(x) <= corridor && Math.abs(z) > corridor) ||
                    (Math.abs(z) <= corridor && Math.abs(x) > corridor)) continue;
            int groundY = Integer.MIN_VALUE;
            for (int offset = -1; offset <= depth; offset++) {
                int y = center.getBlockY() - offset;
                Block candidateGround = center.getWorld().getBlockAt(center.getBlockX() + x, y, center.getBlockZ() + z);
                if (candidateGround.getType().isSolid() && !candidateGround.isLiquid()) { groundY = y; break; }
            }
            if (groundY == Integer.MIN_VALUE) continue;
            Block block = center.getWorld().getBlockAt(center.getBlockX() + x, groundY + 1, center.getBlockZ() + z);
            if (!block.getType().isAir() || block.isLiquid()) continue;
            // Test the full two-block player-height volume, not merely the block center.
            BoundingBox occupiedSpace = new BoundingBox(block.getX() + .02, block.getY() + .02, block.getZ() + .02,
                    block.getX() + .98, block.getY() + 1.98, block.getZ() + .98);
            boolean occupied = !center.getWorld().getNearbyEntities(occupiedSpace).isEmpty();
            if (occupied) continue;
            // Do not create an eruption immediately beside any player, including the owner.
            boolean nearPlayer = center.getWorld().getNearbyEntities(block.getLocation().add(.5, 0, .5), clearance, 2.0, clearance)
                    .stream().filter(entity -> entity instanceof Player)
                    .anyMatch(entity -> entity.getLocation().distanceSquared(block.getLocation().add(.5, 0, .5)) < clearance * clearance);
            if (nearPlayer) continue;
            Location key = block.getLocation();
            ShadowCell cell = shadowCells.get(key);
            if (cell != null) {
                if (block.getType() == Material.SCULK) { cell.leases++; leased.add(key); }
                continue;
            }
            cell = new ShadowCell(block.getBlockData().clone());
            shadowCells.put(key, cell);
            block.setType(Material.SCULK, false);
            String chunkKey = chunkKey(block.getWorld(), block.getChunk().getX(), block.getChunk().getZ());
            int chunkCount = shadowChunkLeases.getOrDefault(chunkKey, 0);
            if (chunkCount == 0) block.getWorld().addPluginChunkTicket(block.getChunk().getX(), block.getChunk().getZ(), plugin);
            shadowChunkLeases.put(chunkKey, chunkCount + 1);
            leased.add(key);
        }
        shadowByOwner.put(player.getUniqueId(), leased);
        BukkitTask oldTask = shadowTasks.remove(player.getUniqueId());
        if (oldTask != null) oldTask.cancel();
        BukkitTask restoreTask = plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> releaseShadow(player.getUniqueId()), durationTicks);
        shadowTasks.put(player.getUniqueId(), restoreTask);
        player.getWorld().spawnParticle(Particle.SCULK_SOUL, player.getLocation(), 100, radius/2, 1, radius/2, .02);
    }

    private void applyShadowEffect(UUID owner, LivingEntity target, PotionEffectType type, int durationTicks) {
        PotionEffect previous = target.getPotionEffect(type);
        if (previous != null) return; // Never overwrite an effect supplied by another source.
        PotionEffect applied = new PotionEffect(type, durationTicks, 0, true, false, true);
        if (!target.addPotionEffect(applied, true)) return;
        ShadowEffectState state = shadowEffectsByOwner
                .computeIfAbsent(owner, key -> new HashMap<>())
                .computeIfAbsent(target.getUniqueId(), key -> new ShadowEffectState());
        state.amplifiers.put(type, 0);
        state.expiries.put(type, System.currentTimeMillis() + durationTicks * 50L);
    }

    private void restoreShadowEffects(UUID owner) {
        Map<UUID, ShadowEffectState> effects = shadowEffectsByOwner.remove(owner);
        if (effects == null) return;
        long now = System.currentTimeMillis();
        for (var targetEntry : effects.entrySet()) {
            Entity entity = Bukkit.getEntity(targetEntry.getKey());
            if (!(entity instanceof LivingEntity living)) continue;
            ShadowEffectState state = targetEntry.getValue();
            for (var effectEntry : state.amplifiers.entrySet()) {
                PotionEffectType type = effectEntry.getKey();
                PotionEffect current = living.getPotionEffect(type);
                long expected = Math.max(0L, (state.expiries.getOrDefault(type, 0L) - now) / 50L);
                if (current == null || current.getAmplifier() != effectEntry.getValue()
                        || current.getDuration() > expected + 2L) continue;
                living.removePotionEffect(type);
            }
        }
    }

    private void releaseTargetShadowEffects(UUID targetId) {
        for (UUID owner : new HashSet<>(shadowEffectsByOwner.keySet())) {
            Map<UUID, ShadowEffectState> effects = shadowEffectsByOwner.get(owner);
            if (effects == null) continue;
            ShadowEffectState removed = effects.remove(targetId);
            if (removed == null) continue;
            Entity entity = Bukkit.getEntity(targetId);
            if (!(entity instanceof LivingEntity living)) continue;
            for (var entry : removed.amplifiers.entrySet()) {
                PotionEffect current = living.getPotionEffect(entry.getKey());
                long expected = Math.max(0L, (removed.expiries.getOrDefault(entry.getKey(), 0L) - System.currentTimeMillis()) / 50L);
                if (current != null && current.getAmplifier() == entry.getValue()
                        && current.getDuration() <= expected + 2L) living.removePotionEffect(entry.getKey());
            }
            if (effects.isEmpty()) shadowEffectsByOwner.remove(owner);
        }
    }

    private void releaseShadow(UUID owner) {
        restoreShadowEffects(owner);
        BukkitTask task = shadowTasks.remove(owner);
        if (task != null && !task.isCancelled()) task.cancel();
        Set<Location> leased = shadowByOwner.remove(owner);
        if (leased == null) return;
        for (Location key : leased) {
            ShadowCell cell = shadowCells.get(key);
            if (cell == null) continue;
            cell.leases--;
            if (cell.leases > 0) continue;
            Block block = key.getBlock();
            if (cell.restoreAllowed && block.getType() == Material.SCULK) block.setBlockData(cell.original, false);
            shadowCells.remove(key);
            World world = key.getWorld();
            if (world != null) {
                String chunkKey = chunkKey(world, key.getBlockX() >> 4, key.getBlockZ() >> 4);
                int remaining = shadowChunkLeases.getOrDefault(chunkKey, 1) - 1;
                if (remaining <= 0) {
                    shadowChunkLeases.remove(chunkKey);
                    world.removePluginChunkTicket(key.getBlockX() >> 4, key.getBlockZ() >> 4, plugin);
                } else shadowChunkLeases.put(chunkKey, remaining);
            }
        }
    }

    public void markShadowModified(Location location) {
        if (location == null || location.getWorld() == null) return;
        ShadowCell cell = shadowCells.get(new Location(location.getWorld(), location.getBlockX(), location.getBlockY(), location.getBlockZ()));
        if (cell != null) cell.restoreAllowed = false;
    }

    private String chunkKey(World world, int x, int z) { return world.getUID() + ":" + x + ":" + z; }

    public void onKill(Player killer) {
        int max = plugin.getConfig().getInt("spear.lunge-max-level", 10);
        if (level(killer) < max) { levels.put(killer.getUniqueId(), level(killer)+1); killer.sendMessage("§cGOD SPEAR Lunge Level: §f"+level(killer)+"/"+max); save(); }
    }

    /** Clear temporary spear ownership effects when the player no longer holds GOD SPEAR. */
    public void releaseIfNotHeld(Player player) {
        if (player == null || !player.isOnline()) return;
        if (plugin.getWeapons().isSpear(player.getInventory().getItemInMainHand())
                || plugin.getWeapons().isSpear(player.getInventory().getItemInOffHand())) return;
        // The real weapon is escrowed during its own shower; let that animation finish.
        if (showersByOwner.containsKey(player.getUniqueId())) return;
        // Only release effects owned by this wielder. Do not clear Slowness that
        // another player's active shower legitimately applied to this player.
        releaseShadow(player.getUniqueId());
    }

    public void clearPlayer(UUID id) { clearPlayer(id, null); }

    public void clearPlayer(UUID id, List<ItemStack> deathDrops) {
        ShowerState shower = showersByOwner.get(id);
        if (shower != null) {
            if (deathDrops != null && !shower.weaponRestored && shower.originalWeapon != null) {
                deathDrops.add(shower.originalWeapon.clone());
                shower.originalWeapon = null;
                shower.weaponRestored = true;
            }
            finishShower(shower);
        }
        releaseTargetShadowEffects(id);
        OwnedSlowness targetEffect = ownedSlowness.get(id);
        if (targetEffect != null) {
            ShowerState source = showersByOwner.get(targetEffect.owner);
            if (source != null) removeOwnedSlowness(source, id);
            else {
                Entity target = Bukkit.getEntity(id);
                if (target instanceof LivingEntity living) {
                    PotionEffect current = living.getPotionEffect(PotionEffectType.SLOWNESS);
                    if (current != null && current.getAmplifier() == targetEffect.amplifier
                            && current.getDuration() <= targetEffect.durationTicks + 1) {
                        living.removePotionEffect(PotionEffectType.SLOWNESS);
                        if (targetEffect.previous != null) {
                            long elapsed = Math.max(0, (System.currentTimeMillis() - targetEffect.startedAtMillis) / 50L);
                            int remaining = (int)Math.max(0, targetEffect.previous.getDuration() - elapsed);
                            if (remaining > 0) living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                                    remaining, targetEffect.previous.getAmplifier(), targetEffect.previous.isAmbient(),
                                    targetEffect.previous.hasParticles(), targetEffect.previous.hasIcon()), true);
                        }
                    }
                }
                ownedSlowness.remove(id);
            }
        }
        releaseShadow(id);
    }

    public void cleanup() {
        for (ShowerState shower : new ArrayList<>(showersByOwner.values())) finishShower(shower);
        for (UUID owner : new HashSet<>(shadowByOwner.keySet())) releaseShadow(owner);
        for (String key : new HashSet<>(shadowChunkLeases.keySet())) {
            String[] parts=key.split(":");
            if(parts.length==3) {
                World world=Bukkit.getWorld(UUID.fromString(parts[0]));
                if(world!=null) world.removePluginChunkTicket(Integer.parseInt(parts[1]),Integer.parseInt(parts[2]),plugin);
            }
        }
        shadowChunkLeases.clear();
        shadowCells.clear();
        shadowByOwner.clear();
        for (UUID owner : new HashSet<>(shadowEffectsByOwner.keySet())) restoreShadowEffects(owner);
        shadowEffectsByOwner.clear();
        shadowTasks.values().forEach(BukkitTask::cancel);
        shadowTasks.clear();
    }

}
