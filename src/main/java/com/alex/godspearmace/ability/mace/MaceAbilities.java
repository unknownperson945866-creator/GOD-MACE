package com.alex.godspearmace.ability.mace;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import java.util.*;

public final class MaceAbilities {
    private final GodSpearMacePlugin plugin;
    private final Map<UUID, LinkedHashMap<UUID, Long>> hitWindows = new HashMap<>();
    private final Map<UUID, Integer> chains = new HashMap<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();
    private final Set<UUID> groundBreakerLock = new HashSet<>();
    private final Set<UUID> internalDamage = new HashSet<>();
    private final Map<UUID, List<UUID>> guards = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, Integer>> grantedAmplifiers = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, Long>> effectExpiries = new HashMap<>();

    public MaceAbilities(GodSpearMacePlugin plugin) { this.plugin = plugin; }

    public void windCharge(Player player) {
        if (!plugin.maceEnabled("wind-charge")) return;
        WindCharge charge = player.getWorld().spawn(player.getEyeLocation().add(player.getLocation().getDirection().multiply(.8)), WindCharge.class);
        charge.setShooter(player);
        charge.setVelocity(player.getLocation().getDirection().multiply(plugin.getConfig().getDouble("mace.wind-charge-speed", 1.6)));
    }

    public void thunderStick(Player player) {
        if (!plugin.maceEnabled("thunder-stick")) return;
        double radius = plugin.getConfig().getDouble("mace.thunder-stick-radius", 20);
        double damage = plugin.getConfig().getDouble("mace.thunder-stick-damage", 8);
        Random random = new Random();
        for (int i = 0; i < 24; i++) {
            double angle = random.nextDouble() * Math.PI * 2, distance = Math.sqrt(random.nextDouble()) * radius;
            player.getWorld().strikeLightningEffect(player.getLocation().clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance));
        }
        for (LivingEntity target : plugin.getProtection().nearby(player, radius)) abilityDamage(player, target, damage);
        player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, player.getLocation(), 90, radius / 2, 1.5, radius / 2, .08);
    }

    public void angelBeam(Player player) {
        if (!plugin.maceEnabled("angel-beam")) return;
        double radius = plugin.getConfig().getDouble("mace.angel-beam-radius", 7);
        double damage = plugin.getConfig().getDouble("mace.angel-beam-damage", 8);
        for (LivingEntity target : plugin.getProtection().nearby(player, radius)) {
            abilityDamage(player, target, damage);
            target.getWorld().spawnParticle(Particle.END_ROD, target.getLocation().add(0, 1, 0), 20, .5, .8, .5, .04);
        }
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 1, 1.2f);
    }

    public void onSuccessfulHit(Player player, EntityDamageByEntityEvent event) {
        if (!plugin.getWeapons().isMace(player.getInventory().getItemInMainHand()) || !plugin.getProtection().canTarget(player, event.getEntity())) return;
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        long reset = plugin.getConfig().getLong("mace.divine-protection-reset-ticks", 50) * 50L;
        if (now - lastHit.getOrDefault(id, 0L) > reset) chains.put(id, 0);
        lastHit.put(id, now);
        int count = chains.merge(id, 1, Integer::sum);
        if (plugin.maceEnabled("divine-protection")) applyDivine(player, count);

        if (event.getEntity() instanceof Player victim) {
            LinkedHashMap<UUID, Long> hits = hitWindows.computeIfAbsent(id, key -> new LinkedHashMap<>());
            hits.entrySet().removeIf(entry -> now - entry.getValue() > plugin.getConfig().getLong("mace.ground-breaker-window-ticks", 40) * 50L);
            hits.put(victim.getUniqueId(), now);
            if (hits.size() >= plugin.getConfig().getInt("mace.ground-breaker-distinct-players", 3) && groundBreakerLock.add(id)) {
                hits.clear();
                if (plugin.maceEnabled("ground-breaker")) groundBreaker(player);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> groundBreakerLock.remove(id), 3L);
            }
        }
    }

    private void applyDivine(Player player, int hits) {
        int strength = hits >= 7 ? 4 : hits >= 6 ? 3 : hits >= 5 ? 2 : hits >= 4 ? 1 : -1;
        if (strength >= 0) grantWithoutClobbering(player, PotionEffectType.STRENGTH, strength, 120);
        if (hits >= 2) grantWithoutClobbering(player, PotionEffectType.SPEED, Math.min(3, (hits - 2) / 2), 120);
        if (hits >= 3) grantWithoutClobbering(player, PotionEffectType.REGENERATION, Math.min(2, (hits - 3) / 2), 100);
    }

    private void grantWithoutClobbering(Player player, PotionEffectType type, int amplifier, int duration) {
        UUID id = player.getUniqueId();
        Map<PotionEffectType, Integer> applied = grantedAmplifiers.computeIfAbsent(id, key -> new HashMap<>());
        PotionEffect current = player.getPotionEffect(type);
        Integer ownedAmplifier = applied.get(type);
        // Never replace a potion effect that this plugin did not create.
        if (current != null && (ownedAmplifier == null || current.getAmplifier() != ownedAmplifier)) return;
        if (current != null && current.getAmplifier() > amplifier) return;
        if (current != null) {
            long expectedExpiry = effectExpiries.getOrDefault(id, Map.of()).getOrDefault(type, 0L);
            long expectedRemaining = Math.max(0L, (expectedExpiry - System.currentTimeMillis()) / 50L);
            if (current.getDuration() > expectedRemaining + 5L) return; // another plugin refreshed it
        }
        applied.put(type, amplifier);
        long expiry = System.currentTimeMillis() + duration * 50L;
        effectExpiries.computeIfAbsent(id, key -> new HashMap<>()).put(type, expiry);
        player.addPotionEffect(new PotionEffect(type, duration, amplifier, true, false, true), true);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> clearOwnedEffectTracking(player, type, amplifier, expiry), duration + 1L);
    }

    private void clearOwnedEffectTracking(Player player, PotionEffectType type, int expectedAmplifier, long expectedExpiry) {
        UUID id = player.getUniqueId();
        Map<PotionEffectType, Integer> applied = grantedAmplifiers.get(id);
        Map<PotionEffectType, Long> expiries = effectExpiries.get(id);
        if (applied == null || expiries == null || !Objects.equals(applied.get(type), expectedAmplifier)
                || !Objects.equals(expiries.get(type), expectedExpiry)) return;
        // The potion expires naturally. Do not remove it: another plugin/player may have refreshed it.
        applied.remove(type);
        expiries.remove(type);
    }

    private void groundBreaker(Player player) {
        double radius = plugin.getConfig().getDouble("mace.ground-breaker-radius", 6);
        double damage = plugin.getConfig().getDouble("mace.ground-breaker-damage", 8);
        double knockback = plugin.getConfig().getDouble("mace.ground-breaker-knockback", 1.4);
        for (LivingEntity target : plugin.getProtection().nearby(player, radius)) {
            abilityDamage(player, target, damage);
            Vector velocity = target.getLocation().toVector().subtract(player.getLocation().toVector());
            if (velocity.lengthSquared() > 0) velocity.normalize().multiply(knockback);
            velocity.setY(.55);
            target.setVelocity(velocity);
        }
        player.getWorld().spawnParticle(Particle.EXPLOSION, player.getLocation(), 4, 1, .2, 1, .1);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, .8f, .8f);
    }

    private void abilityDamage(Player owner, LivingEntity target, double amount) {
        internalDamage.add(owner.getUniqueId());
        try { target.damage(amount, owner); } finally { internalDamage.remove(owner.getUniqueId()); }
    }
    public boolean isInternalDamage(Player player) { return internalDamage.contains(player.getUniqueId()); }

    public void healKill(Player player) {
        if (!plugin.maceEnabled("healing-per-kill")) return;
        double max = Objects.requireNonNull(player.getAttribute(Attribute.MAX_HEALTH)).getValue();
        player.setHealth(Math.min(max, player.getHealth() + max));
    }

    public void beyond(Player player) {
        if (!plugin.maceEnabled("beyond")) return;
        double cost = plugin.getConfig().getDouble("mace.beyond-health-cost", 10);
        if (player.getHealth() <= cost) { player.sendMessage("§cNot enough health to summon guards."); return; }
        player.setHealth(player.getHealth() - cost);
        plugin.getCooldowns().set(player.getUniqueId(), "mace_beyond", plugin.getConfig().getLong("mace.beyond-cooldown-seconds", 300));
        List<UUID> spawned = new ArrayList<>();
        for (Player enemy : plugin.getServer().getOnlinePlayers()) {
            if (enemy == player || enemy.getWorld() != player.getWorld() || !plugin.getProtection().canTarget(player, enemy)
                    || enemy.getLocation().distanceSquared(player.getLocation()) > Math.pow(plugin.getConfig().getDouble("mace.beyond-radius", 20), 2)) continue;
            for (int i = 0; i < plugin.getConfig().getInt("mace.beyond-guards-per-enemy", 2); i++) {
                Location spawn = player.getLocation().clone().add(i == 0 ? 1 : -1, 0, 0);
                IronGolem guard = player.getWorld().spawn(spawn, IronGolem.class);
                guard.setCustomName("§6Divine Guard"); guard.setCustomNameVisible(false); guard.setPlayerCreated(true); guard.setPersistent(false);
                guard.getPersistentDataContainer().set(new NamespacedKey(plugin, "guard_owner"), PersistentDataType.STRING, player.getUniqueId().toString());
                guard.setTarget(enemy); spawned.add(guard.getUniqueId());
            }
        }
        guards.put(player.getUniqueId(), spawned);
        long duration = plugin.getConfig().getLong("mace.beyond-duration-seconds", 60) * 20;
        new BukkitRunnable() { public void run() { removeGuards(player.getUniqueId()); } }.runTaskLater(plugin, duration);
        new BukkitRunnable() { public void run() {
            if (!player.isOnline() || guards.get(player.getUniqueId()) == null) { cancel(); return; }
            for (UUID uid : new ArrayList<>(guards.get(player.getUniqueId()))) {
                Entity entity = Bukkit.getEntity(uid);
                if (!(entity instanceof IronGolem guard) || !guard.isValid()) continue;
                LivingEntity target = guard.getTarget();
                if (target == null || !plugin.getProtection().canTarget(player, target) || target.getWorld() != player.getWorld()) {
                    Player next = plugin.getServer().getOnlinePlayers().stream().filter(candidate -> candidate != player && candidate.getWorld() == player.getWorld()
                            && plugin.getProtection().canTarget(player, candidate)).min(Comparator.comparingDouble(candidate -> candidate.getLocation().distanceSquared(guard.getLocation()))).orElse(null);
                    guard.setTarget(next);
                }
            }
        } }.runTaskTimer(plugin, 20L, 20L);
    }

    private void removeGuards(UUID owner) {
        List<UUID> list = guards.remove(owner);
        if (list != null) for (UUID uid : list) { Entity entity = Bukkit.getEntity(uid); if (entity != null) entity.remove(); }
    }
    public void cleanupOwner(UUID owner) {
        hitWindows.remove(owner); chains.remove(owner); lastHit.remove(owner); groundBreakerLock.remove(owner); internalDamage.remove(owner);
        grantedAmplifiers.remove(owner); effectExpiries.remove(owner);
        removeGuards(owner);
    }
    public void cleanup() {
        for (UUID owner : new HashSet<>(guards.keySet())) removeGuards(owner);
        for (Player player : Bukkit.getOnlinePlayers()) cleanupOwner(player.getUniqueId());
        hitWindows.clear(); chains.clear(); lastHit.clear(); groundBreakerLock.clear(); internalDamage.clear(); grantedAmplifiers.clear(); effectExpiries.clear();
    }
}
