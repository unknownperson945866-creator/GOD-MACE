package com.alex.godspearmace.ability.spear;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.bukkit.util.BoundingBox;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.File;
import java.util.*;

public final class SpearAbilities {
    private final GodSpearMacePlugin plugin;
    private final Map<UUID, Integer> levels = new HashMap<>();
    private final Map<UUID, ThrowState> throwsByOwner = new HashMap<>();
    private final Map<Location, ShadowCell> shadowCells = new HashMap<>();
    private final Map<String, Integer> shadowChunkLeases = new HashMap<>();
    private final Map<UUID, Set<Location>> shadowByOwner = new HashMap<>();
    private final Map<UUID, BukkitTask> shadowTasks = new HashMap<>();

    private static final String THROW_OWNER_KEY = "spear_throw_owner";
    private static final class ThrowState {
        final UUID owner; final UUID displayEntity; final ItemStack stack; Location lastLocation; BukkitRunnable task;
        boolean ticketHeld; World ticketWorld; int ticketX; int ticketZ;
        ThrowState(UUID owner, UUID displayEntity, ItemStack stack, Location lastLocation) {
            this.owner=owner; this.displayEntity=displayEntity; this.stack=stack.clone(); this.lastLocation=lastLocation.clone();
        }
    }
    private static final class ShadowCell {
        final BlockData original; int leases; boolean restoreAllowed=true;
        ShadowCell(BlockData original) { this.original=original; this.leases=1; }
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
        Vector first = direction.clone().multiply(2.3); first.setY(Math.max(.2, first.getY()+.2)); player.setVelocity(first);
        player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, player.getLocation(), 8, .5, .5, .5, .1);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || player.isDead()) return;
            Vector second = direction.clone().multiply(1.8); second.setY(Math.max(.15, second.getY()+.1)); player.setVelocity(second);
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 14, .4, .4, .4, .06);
        }, 2L);
    }

    /**
     * Throws the unique GOD SPEAR as a persistent ItemDisplay. The display carries the
     * original custom ItemStack/model but is not a pickup entity; recovery owns the only
     * inventory copy and removes the display before returning it.
     */
    public void throwSpear(Player player, ItemStack usingItem) {
        if (!plugin.spearEnabled("spear-throw") || throwsByOwner.containsKey(player.getUniqueId())) return;
        if (usingItem == null || !plugin.getWeapons().isSpear(usingItem)) return;

        boolean inMain = plugin.getWeapons().isSpear(player.getInventory().getItemInMainHand())
                && player.getInventory().getItemInMainHand().isSimilar(usingItem);
        boolean inOff = !inMain && plugin.getWeapons().isSpear(player.getInventory().getItemInOffHand())
                && player.getInventory().getItemInOffHand().isSimilar(usingItem);
        if (!inMain && !inOff) return;

        ItemStack original = usingItem.clone();
        Vector direction = player.getEyeLocation().getDirection().normalize();
        Vector right = direction.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 0.0001) right = player.getLocation().getDirection().clone().crossProduct(new Vector(1, 0, 0));
        right.normalize();
        Location start = player.getEyeLocation().clone().add(right.multiply(.28)).add(direction.clone().multiply(.55)).subtract(0, .22, 0);

        ItemDisplay display = player.getWorld().spawn(start, ItemDisplay.class, entity -> {
            entity.setItemStack(original.clone());
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setSilent(true);
            entity.setPersistent(true);
            entity.setInterpolationDelay(0);
            entity.setInterpolationDuration(2);
            entity.setTeleportDuration(1);
            entity.getPersistentDataContainer().set(new NamespacedKey(plugin, THROW_OWNER_KEY),
                    PersistentDataType.STRING, player.getUniqueId().toString());
        });

        // Remove the one inventory copy only after the non-pickup display exists.
        if (inMain) player.getInventory().setItemInMainHand(null);
        else player.getInventory().setItemInOffHand(null);

        ThrowState state = new ThrowState(player.getUniqueId(), display.getUniqueId(), original, start);
        throwsByOwner.put(player.getUniqueId(), state);
        updateThrowChunkTicket(state, start);
        double maxDistance = Math.max(0, plugin.getConfig().getDouble("spear.throw-max-distance", 28.0));
        double speed = Math.max(.1, plugin.getConfig().getDouble("spear.throw-speed", 1.2));
        double hitRadius = Math.max(.1, plugin.getConfig().getDouble("spear.throw-hit-radius", 1.1));
        double targetLine = Math.max(0, plugin.getConfig().getDouble("spear.throw-target-line", 10.0));
        double damage = Math.max(0, plugin.getConfig().getDouble("spear.throw-damage", 9.0));
        Set<UUID> struck = new HashSet<>();

        state.task = new BukkitRunnable() {
            private int releaseTicks = 0;
            private double travelled = 0;
            private double roll = 0;
            private boolean returning = false;

            @Override public void run() {
                Player owner = Bukkit.getPlayer(state.owner);
                Entity found = Bukkit.getEntity(state.displayEntity);
                if (owner == null || !owner.isOnline() || owner.isDead()
                        || !(found instanceof ItemDisplay spear) || !spear.isValid()
                        || owner.getWorld() != spear.getWorld()) {
                    recover(state, owner);
                    cancel();
                    return;
                }

                // Five-tick hand-to-flight release with eased movement, a small lift,
                // scale-up and spin so the throw is clearly visible before full-speed flight.
                if (releaseTicks < 5 && !returning) {
                    releaseTicks++;
                    double progress = releaseTicks / 5.0;
                    double eased = progress * progress * (3.0 - 2.0 * progress);
                    Location release = start.clone()
                            .add(direction.clone().multiply(.78 * eased))
                            .add(0, Math.sin(progress * Math.PI) * .14, 0);
                    state.lastLocation = release.clone();
                    spear.teleport(release);
                    updateThrowChunkTicket(state, release);
                    setSpearPose(spear, direction, roll, .55f + (float) eased * .45f);
                    spear.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, release, 2,
                            .035, .035, .035, .005);
                    roll += .22;
                    return;
                }

                if (!returning) {
                    if (travelled >= maxDistance) {
                        returning = true;
                        return;
                    }
                    double step = Math.min(speed, maxDistance - travelled);
                    Location next = spear.getLocation().clone().add(direction.clone().multiply(step));
                    if (next.getBlock().getType().isSolid()) {
                        impact(next, false);
                        returning = true;
                        return;
                    }
                    spear.teleport(next);
                    updateThrowChunkTicket(state, next);
                    travelled += step;
                    state.lastLocation = next.clone();
                    roll += .34;

                    if (travelled <= targetLine) {
                        for (Entity entity : next.getWorld().getNearbyEntities(next, hitRadius, hitRadius, hitRadius)) {
                            if (!(entity instanceof LivingEntity living) || !plugin.getProtection().canTarget(owner, living)
                                    || struck.contains(living.getUniqueId())) continue;
                            struck.add(living.getUniqueId());
                            living.damage(damage, owner);
                            Location hit = living.getLocation().clone().add(0, Math.max(.5, living.getHeight() * .55), 0);
                            impact(hit, true);
                            returning = true;
                            break;
                        }
                    }
                    setSpearPose(spear, direction, roll, 1.0f);
                } else {
                    Vector toOwner = owner.getEyeLocation().toVector().subtract(spear.getLocation().toVector());
                    if (toOwner.length() <= 1.15) {
                        recover(state, owner);
                        cancel();
                        return;
                    }
                    Vector returnDirection = toOwner.clone().normalize();
                    double returnStep = Math.min(speed * 1.45, toOwner.length());
                    Location next = spear.getLocation().clone().add(returnDirection.multiply(returnStep));
                    spear.teleport(next);
                    updateThrowChunkTicket(state, next);
                    state.lastLocation = next.clone();
                    // Keep the point aimed along the curved return path while the roll eases down.
                    roll += .24;
                    setSpearPose(spear, toOwner.normalize(), roll, 1.0f);
                    spear.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, next, 2, .035, .035, .035, .005);
                }
            }

            private void impact(Location at, boolean targetHit) {
                World world = at.getWorld();
                if (world == null) return;
                world.spawnParticle(Particle.FLASH, at, 1, 0, 0, 0, 0);
                world.spawnParticle(Particle.CRIT, at, targetHit ? 18 : 8, .22, .3, .22, .18);
                world.spawnParticle(Particle.ELECTRIC_SPARK, at, targetHit ? 14 : 6, .2, .25, .2, .08);
                world.playSound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, .8f, targetHit ? 1.25f : .9f);
            }
        };
        state.task.runTaskTimer(plugin, 1L, 1L);
        player.getWorld().playSound(start, Sound.ENTITY_ARROW_SHOOT, .7f, 1.35f);
        player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, start, 1, 0, 0, 0, 0);
    }

    /** Local model +Y is the spear point. Rotate it onto the current travel vector. */
    private void setSpearPose(ItemDisplay display, Vector travel, double roll, float scale) {
        Vector direction = travel.clone();
        if (direction.lengthSquared() < 0.0001) return;
        direction.normalize();
        // The custom 3D model points along local +Y. First align that point with
        // the flight vector, then apply roll around the spear's own long axis.
        Quaternionf align = new Quaternionf().rotationTo(0, 1, 0,
                (float) direction.getX(), (float) direction.getY(), (float) direction.getZ());
        Quaternionf spin = new Quaternionf().fromAxisAngleRad(0, 1, 0, (float) roll);
        align.mul(spin);
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(2);
        display.setTransformation(new Transformation(new Vector3f(0, 0, 0), align,
                new Vector3f(scale, scale, scale), new Quaternionf()));
    }

    private void recover(ThrowState state, Player owner) {
        Entity entity = Bukkit.getEntity(state.displayEntity);
        if (entity != null) entity.remove();
        throwsByOwner.remove(state.owner, state);
        releaseThrowChunkTicket(state);
        if (state.task != null) state.task.cancel();
        if (owner != null && owner.isOnline()) {
            Map<Integer, ItemStack> overflow = owner.getInventory().addItem(state.stack.clone());
            for (ItemStack item : overflow.values()) owner.getWorld().dropItemNaturally(owner.getLocation(), item);
        } else if (state.lastLocation.getWorld() != null) {
            state.lastLocation.getWorld().dropItemNaturally(state.lastLocation, state.stack.clone());
        }
    }

    /** Keep the non-pickup display loaded while it owns the one removed inventory item. */
    private void updateThrowChunkTicket(ThrowState state, Location location) {
        World world = location.getWorld();
        if (world == null) return;
        int x = location.getBlockX() >> 4, z = location.getBlockZ() >> 4;
        if (state.ticketHeld && state.ticketWorld == world && state.ticketX == x && state.ticketZ == z) return;
        world.addPluginChunkTicket(x, z, plugin);
        releaseThrowChunkTicket(state);
        state.ticketWorld = world;
        state.ticketX = x;
        state.ticketZ = z;
        state.ticketHeld = true;
    }

    private void releaseThrowChunkTicket(ThrowState state) {
        if (!state.ticketHeld || state.ticketWorld == null) return;
        state.ticketWorld.removePluginChunkTicket(state.ticketX, state.ticketZ, plugin);
        state.ticketHeld = false;
        state.ticketWorld = null;
    }

    /** Recover a display left in a saved chunk by an unexpected server/plugin stop. */
    public void recoverOrphanedThrowDisplay(ItemDisplay display) {
        String raw = display.getPersistentDataContainer().get(new NamespacedKey(plugin, THROW_OWNER_KEY), PersistentDataType.STRING);
        if (raw == null) return;
        UUID ownerId;
        try { ownerId = UUID.fromString(raw); } catch (IllegalArgumentException ex) { display.remove(); return; }
        if (throwsByOwner.containsKey(ownerId)) return;
        ItemStack original = display.getItemStack();
        Location location = display.getLocation().clone();
        display.remove();
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null && owner.isOnline()) {
            Map<Integer, ItemStack> overflow = owner.getInventory().addItem(original.clone());
            for (ItemStack item : overflow.values()) owner.getWorld().dropItemNaturally(owner.getLocation(), item);
        } else if (location.getWorld() != null) location.getWorld().dropItemNaturally(location, original.clone());
    }

    public void recoverLoadedThrowDisplays() {
        for (World world : Bukkit.getWorlds()) for (org.bukkit.Chunk chunk : world.getLoadedChunks())
            for (Entity entity : chunk.getEntities()) if (entity instanceof ItemDisplay display)
                recoverOrphanedThrowDisplay(display);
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
            entity.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, durationTicks, 0, true, false, true));
            entity.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, durationTicks, 0, true, false, true));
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

    private void releaseShadow(UUID owner) {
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

    public boolean isThrowing(UUID owner) { return throwsByOwner.containsKey(owner); }

    public void clearPlayer(UUID id) {
        ThrowState state = throwsByOwner.get(id);
        if (state != null) recover(state, Bukkit.getPlayer(id));
        releaseShadow(id);
    }
    public void cleanup() {
        for (ThrowState state : new ArrayList<>(throwsByOwner.values())) recover(state, Bukkit.getPlayer(state.owner));
        for (UUID owner : new HashSet<>(shadowByOwner.keySet())) releaseShadow(owner);
        for (String key : new HashSet<>(shadowChunkLeases.keySet())) { String[] parts=key.split(":"); if(parts.length==3) { World world=Bukkit.getWorld(UUID.fromString(parts[0])); if(world!=null) world.removePluginChunkTicket(Integer.parseInt(parts[1]),Integer.parseInt(parts[2]),plugin); } }
        shadowChunkLeases.clear();
        shadowCells.clear();
        shadowByOwner.clear();
        shadowTasks.values().forEach(BukkitTask::cancel);
        shadowTasks.clear();
    }
}
