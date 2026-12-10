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

    private static final class ThrowState {
        final UUID owner; final UUID itemEntity; final ItemStack stack; final Location lastLocation; BukkitRunnable task;
        ThrowState(UUID owner, UUID itemEntity, ItemStack stack, Location lastLocation) { this.owner=owner; this.itemEntity=itemEntity; this.stack=stack; this.lastLocation=lastLocation; }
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

    /** Loyalty-style motion of the actual unique GOD SPEAR ItemStack; not a Trident or ItemDisplay. */
    public void throwSpear(Player player, ItemStack usingItem) {
        if (!plugin.spearEnabled("spear-throw") || throwsByOwner.containsKey(player.getUniqueId())) return;
        ItemStack held = usingItem == null ? null : usingItem.clone();
        if (!plugin.getWeapons().isSpear(held)) return;
        Location start = player.getEyeLocation().add(player.getLocation().getDirection().multiply(.8));
        Item projectile = player.getWorld().dropItem(start, held);
        projectile.setPickupDelay(Integer.MAX_VALUE);
        projectile.setCanPlayerPickup(false);
        projectile.setCanMobPickup(false);
        projectile.setUnlimitedLifetime(true);
        projectile.setVelocity(new Vector(0, 0, 0));
        projectile.setGravity(false);
        projectile.setInvulnerable(true);
        projectile.getPersistentDataContainer().set(new NamespacedKey(plugin, "spear_throw_owner"), PersistentDataType.STRING, player.getUniqueId().toString());
        if (player.getInventory().getItemInMainHand().isSimilar(usingItem)) player.getInventory().setItemInMainHand(null);
        else if (player.getInventory().getItemInOffHand().isSimilar(usingItem)) player.getInventory().setItemInOffHand(null);
        else { projectile.remove(); return; }

        ThrowState state = new ThrowState(player.getUniqueId(), projectile.getUniqueId(), held, start.clone());
        throwsByOwner.put(player.getUniqueId(), state);
        Vector direction = player.getLocation().getDirection().normalize();
        double maxDistance = plugin.getConfig().getDouble("spear.throw-max-distance", 28);
        double speed = plugin.getConfig().getDouble("spear.throw-speed", 1.2);
        double hitRadius = plugin.getConfig().getDouble("spear.throw-hit-radius", 1.1);
        double targetLine = plugin.getConfig().getDouble("spear.throw-target-line", 10.0);
        Set<UUID> struck = new HashSet<>();
        state.task = new BukkitRunnable() {
            double travelled = 0; boolean returning = false;
            @Override public void run() {
                Player owner = Bukkit.getPlayer(state.owner);
                Entity found = Bukkit.getEntity(state.itemEntity);
                if (owner == null || !owner.isOnline() || !(found instanceof Item item) || !item.isValid() || owner.getWorld() != item.getWorld()) { recover(state, owner); cancel(); return; }
                if (!returning) {
                    Location next = item.getLocation().clone().add(direction.clone().multiply(speed));
                    if (next.getBlock().getType().isSolid() || travelled >= maxDistance) returning = true;
                    else {
                        item.teleport(next); item.setVelocity(new Vector(0,0,0)); travelled += speed;
                        if (travelled <= targetLine) for (Entity entity : next.getWorld().getNearbyEntities(next, hitRadius, hitRadius, hitRadius)) {
                            if (entity instanceof LivingEntity living && plugin.getProtection().canTarget(owner, entity) && struck.add(entity.getUniqueId())) living.damage(plugin.getConfig().getDouble("spear.throw-damage", 9), owner);
                        }
                    }
                } else {
                    Vector back = owner.getEyeLocation().toVector().subtract(item.getLocation().toVector());
                    if (back.length() < 1.5) { recover(state, owner); cancel(); return; }
                    Location next = item.getLocation().clone().add(back.normalize().multiply(Math.min(speed * 1.5, back.length())));
                    item.teleport(next); item.setVelocity(new Vector(0,0,0));
                }
            }
        };
        state.task.runTaskTimer(plugin, 1L, 1L);
    }

    private void recover(ThrowState state, Player owner) {
        Entity entity = Bukkit.getEntity(state.itemEntity);
        if (entity != null) entity.remove();
        throwsByOwner.remove(state.owner);
        if (state.task != null) state.task.cancel();
        if (owner != null && owner.isOnline()) {
            Map<Integer, ItemStack> overflow = owner.getInventory().addItem(state.stack.clone());
            for (ItemStack item : overflow.values()) owner.getWorld().dropItemNaturally(owner.getLocation(), item);
        } else if (state.lastLocation.getWorld() != null) {
            state.lastLocation.getWorld().dropItemNaturally(state.lastLocation, state.stack.clone());
        }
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
