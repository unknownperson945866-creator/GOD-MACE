package com.alex.godspearmace.ability.mace;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import java.util.*;
import java.io.File;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitTask;

public final class MaceAbilities {
    private final GodSpearMacePlugin plugin;
    private final Map<UUID, LinkedHashMap<UUID, Long>> hitWindows = new HashMap<>();
    private final Map<UUID, Integer> chains = new HashMap<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();
    private final Map<UUID, Integer> angelKillProgress = new HashMap<>();
    private final Set<UUID> angelActive = new HashSet<>();
    private final Set<UUID> lowHealthTriggered = new HashSet<>();
    private final Map<UUID, Map<PotionEffectType, Integer>> angelGrantedAmplifiers = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, Long>> angelEffectExpiries = new HashMap<>();
    private final Set<UUID> thunderTriggerLock = new HashSet<>();
    private final Map<UUID, BukkitTask> angelTasks = new HashMap<>();
    private final Map<UUID, BukkitTask> angelExpiryTasks = new HashMap<>();
    private final Map<UUID, Long> angelDebugTimes = new HashMap<>();
    private final Set<UUID> groundBreakerLock = new HashSet<>();
    private final Set<UUID> internalDamage = new HashSet<>();
    private final Map<UUID, List<UUID>> guards = new HashMap<>();
    private final Map<UUID, BukkitTask> guardTasks = new HashMap<>();
    private final Map<UUID, BukkitTask> guardExpiryTasks = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, Integer>> grantedAmplifiers = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, Long>> effectExpiries = new HashMap<>();

    public MaceAbilities(GodSpearMacePlugin plugin) { this.plugin = plugin; loadAngelProgress(); }

    private File angelProgressFile() { return new File(plugin.getDataFolder(), "angel-aura-progress.yml"); }
    private void loadAngelProgress() {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(angelProgressFile());
        for (String key : data.getKeys(false)) try { angelKillProgress.put(UUID.fromString(key), Math.max(0, data.getInt(key))); } catch (IllegalArgumentException ignored) { }
    }
    private void saveAngelProgress() {
        YamlConfiguration data = new YamlConfiguration();
        angelKillProgress.forEach((id, count) -> data.set(id.toString(), count));
        try { data.save(angelProgressFile()); } catch (Exception ex) { plugin.getLogger().warning("Could not save Angel Aura progression: " + ex.getMessage()); }
    }
    public int angelKillProgress(Player player) { return angelKillProgress.getOrDefault(player.getUniqueId(), 0); }
    private boolean holdsMace(Player player) {
        return plugin.getWeapons().isMace(player.getInventory().getItemInMainHand()) || plugin.getWeapons().isMace(player.getInventory().getItemInOffHand());
    }
    public void checkAngelAura(Player player) {
        if (!plugin.maceEnabled("angel-aura") || !player.isOnline() || player.isDead()) return;
        UUID id = player.getUniqueId();
        if (!holdsMace(player)) {
            angelDebug(id, "check rejected for " + player.getName() + ": GOD MACE is not in either hand", false);
            return;
        }
        double threshold = Math.max(1.0, plugin.getConfig().getDouble("mace.angel-aura.low-health-threshold", 6.0));
        if (player.getHealth() > threshold + 1.0) lowHealthTriggered.remove(id);
        int required = Math.max(1, plugin.getConfig().getInt("mace.angel-aura.required-player-kills", 5));
        angelDebug(id, "progress " + player.getName() + "=" + angelKillProgress(player) + "/" + required
                + ", health=" + player.getHealth() + ", cooldown=" + plugin.getCooldowns().remaining(id, "mace_angel_aura") + "s"
                + ", active=" + angelActive.contains(id), false);
        if (player.getHealth() <= threshold && !lowHealthTriggered.contains(id)
                && tryActivateAngelAura(player, "LOW HEALTH")) lowHealthTriggered.add(id);
        if (angelKillProgress(player) >= required) tryActivateAngelAura(player, "5 KILLS");
    }

    public void onEligiblePlayerKill(Player killer) {
        if (!plugin.maceEnabled("angel-aura") || !holdsMace(killer)) {
            angelDebug(killer.getUniqueId(), "kill progression rejected for " + killer.getName() + ": GOD MACE not held or ability disabled", true);
            return;
        }
        UUID id = killer.getUniqueId();
        int required = Math.max(1, plugin.getConfig().getInt("mace.angel-aura.required-player-kills", 5));
        angelKillProgress.put(id, Math.min(required, angelKillProgress(killer) + 1));
        saveAngelProgress();
        killer.sendMessage("§6Angel Aura progression: §f" + angelKillProgress(killer) + "/" + required);
        checkAngelAura(killer);
    }

    private void angelDebug(UUID id, String message, boolean force) {
        if (!plugin.getConfig().getBoolean("mace.angel-aura.debug", true)) return;
        long now = System.currentTimeMillis();
        long previous = angelDebugTimes.getOrDefault(id, 0L);
        if (!force && now - previous < 2000L) return;
        angelDebugTimes.put(id, now);
        plugin.getLogger().info("[Angel Aura] " + message);
    }
    private boolean tryActivateAngelAura(Player player, String reason) {
        UUID id = player.getUniqueId();
        if (!holdsMace(player)) {
            angelDebug(id, "activation rejected for " + player.getName() + " (" + reason + "): GOD MACE not held", false);
            return false;
        }
        if (angelActive.contains(id)) {
            angelDebug(id, "activation rejected for " + player.getName() + " (" + reason + "): aura already active", false);
            return false;
        }
        if (!plugin.getCooldowns().ready(id, "mace_angel_aura")) {
            angelDebug(id, "activation rejected for " + player.getName() + " (" + reason + "): cooldown "
                    + plugin.getCooldowns().remaining(id, "mace_angel_aura") + "s", false);
            return false;
        }
        int durationSeconds = Math.max(1, plugin.getConfig().getInt("mace.angel-aura.duration-seconds", 10));
        int durationTicks = durationSeconds * 20;
        int level = Math.max(1, Math.min(10, plugin.getConfig().getInt("mace.angel-aura.effect-level", 5)));
        Map<PotionEffectType, String> effects = new LinkedHashMap<>();
        effects.put(PotionEffectType.STRENGTH, "strength");
        effects.put(PotionEffectType.SPEED, "speed");
        effects.put(PotionEffectType.JUMP_BOOST, "jump-boost");
        effects.put(PotionEffectType.REGENERATION, "regeneration");
        effects.put(PotionEffectType.RESISTANCE, "resistance");
        for (var entry : effects.entrySet()) {
            PotionEffectType type = entry.getKey();
            if (!plugin.getConfig().getBoolean("mace.angel-aura.effects." + entry.getValue(), true)) continue;
            if (player.getPotionEffect(type) != null) continue;
            int effectLevel = Math.max(1, Math.min(10, plugin.getConfig().getInt("mace.angel-aura.effect-levels." + entry.getValue(), level)));
            int effectDuration = Math.max(1, plugin.getConfig().getInt("mace.angel-aura.effect-duration-seconds." + entry.getValue(), durationSeconds)) * 20;
            if (player.addPotionEffect(new PotionEffect(type, effectDuration, effectLevel - 1, true, false, true), true)) {
                angelGrantedAmplifiers.computeIfAbsent(id, key -> new HashMap<>()).put(type, effectLevel - 1);
                angelEffectExpiries.computeIfAbsent(id, key -> new HashMap<>())
                        .put(type, System.currentTimeMillis() + effectDuration * 50L);
            }
        }
        double heal = Math.max(0, plugin.getConfig().getDouble("mace.angel-aura.healing-burst", 8.0));
        double maxHealth = Objects.requireNonNull(player.getAttribute(Attribute.MAX_HEALTH)).getValue();
        player.setHealth(Math.min(maxHealth, player.getHealth() + heal));
        plugin.getCooldowns().set(id, "mace_angel_aura", Math.max(0, plugin.getConfig().getLong("mace.angel-aura.cooldown-seconds", 180)));
        if ("5 KILLS".equals(reason)) {
            angelKillProgress.put(id, 0);
            saveAngelProgress();
        }
        angelActive.add(id);
        if (player.getHealth() <= plugin.getConfig().getDouble("mace.angel-aura.low-health-threshold", 6.0)) lowHealthTriggered.add(id);
        player.sendMessage("§6✦ ANGEL AURA ACTIVATED — " + reason);
        angelDebug(id, "activated for " + player.getName() + " — " + reason + "; next cooldown="
                + plugin.getConfig().getLong("mace.angel-aura.cooldown-seconds", 180) + "s; remaining kill progress="
                + angelKillProgress(player), true);
        player.getWorld().playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE,
                (float) plugin.getConfig().getDouble("mace.angel-aura.sound-volume", 1.0),
                (float) plugin.getConfig().getDouble("mace.angel-aura.sound-pitch", 1.2));
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || player.isDead() || !angelActive.contains(id)) { stopAngelAura(id); return; }
            Location center = player.getLocation().add(0, 1.0, 0);
            World world = player.getWorld();
            world.spawnParticle(Particle.END_ROD, center, 8, .55, .75, .55, .015);
            world.spawnParticle(Particle.FIREWORK, center, 5, .4, .6, .4, .01);
            world.spawnParticle(Particle.WAX_ON, center, 8, .7, .85, .7, .01);
        }, 1L, Math.max(2, plugin.getConfig().getLong("mace.angel-aura.particle-period-ticks", 5)));
        angelTasks.put(id, task);
        BukkitTask expiry = plugin.getServer().getScheduler().runTaskLater(plugin, () -> stopAngelAura(id), durationTicks);
        angelExpiryTasks.put(id, expiry);
        return true;
    }
    private void stopAngelAura(UUID id) {
        BukkitTask task = angelTasks.remove(id);
        if (task != null) task.cancel();
        BukkitTask expiry = angelExpiryTasks.remove(id);
        if (expiry != null && !expiry.isCancelled()) expiry.cancel();
        angelActive.remove(id);
        Player player = Bukkit.getPlayer(id);
        Map<PotionEffectType, Integer> applied = angelGrantedAmplifiers.remove(id);
        Map<PotionEffectType, Long> expiries = angelEffectExpiries.remove(id);
        if (player != null && applied != null && expiries != null) {
            long now = System.currentTimeMillis();
            for (var entry : applied.entrySet()) {
                PotionEffect current = player.getPotionEffect(entry.getKey());
                long expected = Math.max(0L, (expiries.getOrDefault(entry.getKey(), 0L) - now) / 50L);
                if (current != null && current.getAmplifier() == entry.getValue()
                        && current.getDuration() <= expected + 2L) player.removePotionEffect(entry.getKey());
            }
        }
    }


    public void windCharge(Player player) {
        if (!plugin.maceEnabled("wind-charge")) return;
        WindCharge charge = player.getWorld().spawn(player.getEyeLocation().add(player.getLocation().getDirection().multiply(.8)), WindCharge.class);
        charge.setShooter(player);
        charge.setVelocity(player.getLocation().getDirection().multiply(plugin.getConfig().getDouble("mace.wind-charge-speed", 1.6)));
    }

    public void thunderStick(Player player) {
        if (!plugin.maceEnabled("thunder-stick") || !plugin.getConfig().getBoolean("mace.thunder-stick-enabled", true)) return;
        UUID owner = player.getUniqueId();
        if (!plugin.getCooldowns().ready(owner, "mace_thunder_stick") || !thunderTriggerLock.add(owner)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> thunderTriggerLock.remove(owner), 1L);
        double radius = Math.max(0, plugin.getConfig().getDouble("mace.thunder-stick-radius", 20));
        double damage = Math.max(0, plugin.getConfig().getDouble("mace.thunder-stick-damage", 8));
        long cooldown = Math.max(0, plugin.getConfig().getLong("mace.thunder-stick-cooldown-seconds", 20));
        plugin.getCooldowns().set(owner, "mace_thunder_stick", cooldown);
        Random random = new Random();
        for (int i = 0; i < Math.max(0, plugin.getConfig().getInt("mace.thunder-stick-strikes", 24)); i++) {
            double angle = random.nextDouble() * Math.PI * 2, distance = Math.sqrt(random.nextDouble()) * radius;
            player.getWorld().strikeLightningEffect(player.getLocation().clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance));
        }
        Set<String> categories = new HashSet<>(plugin.getConfig().getStringList("mace.thunder-stick-target-categories"));
        Set<UUID> hitThisActivation = new HashSet<>();
        for (LivingEntity target : plugin.getProtection().nearby(player, radius)) {
            if (target == player || !isThunderStickEligible(target, categories)
                    || !hitThisActivation.add(target.getUniqueId())) continue;
            abilityDamage(player, target, damage);
        }
        player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, player.getLocation(), 90, radius / 2, 1.5, radius / 2, .08);
    }

    public boolean isThunderStickEligible(LivingEntity target) {
        Set<String> categories = new HashSet<>(plugin.getConfig().getStringList("mace.thunder-stick-target-categories"));
        return target != null && target.isValid() && !target.isDead() && isThunderStickEligible(target, categories);
    }

    private boolean isThunderStickEligible(LivingEntity target, Set<String> categories) {
        if (categories.isEmpty()) return true;
        if (target instanceof Player) return categories.contains("players");
        if (target instanceof Monster) return categories.contains("monsters") || categories.contains("mobs");
        if (target instanceof Animals) return categories.contains("animals") || categories.contains("mobs");
        return categories.contains("mobs");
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
            hits.entrySet().removeIf(entry -> now - entry.getValue() > plugin.getConfig().getLong("mace.ground-breaker-hit-window-ticks", 60) * 50L);
            hits.put(victim.getUniqueId(), now);
            int requiredTargets = Math.max(1, plugin.getConfig().getInt("mace.ground-breaker-distinct-players", 3));
            if (hits.size() >= requiredTargets && groundBreakerLock.add(id)) {
                hits.clear();
                if (plugin.maceEnabled("ground-breaker")) groundBreaker(player);
                long lockTicks = Math.max(1L, plugin.getConfig().getLong("mace.ground-breaker-hit-window-ticks", 60) + 1L);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> groundBreakerLock.remove(id), lockTicks);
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
        if (current != null && (ownedAmplifier == null || current.getAmplifier() != ownedAmplifier)) return;
        if (current != null && current.getAmplifier() > amplifier) return;
        if (current != null) {
            long expectedExpiry = effectExpiries.getOrDefault(id, Map.of()).getOrDefault(type, 0L);
            long expectedRemaining = Math.max(0L, (expectedExpiry - System.currentTimeMillis()) / 50L);
            if (Math.abs(current.getDuration() - expectedRemaining) > 20L) return;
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

    /**
     * Single entry point for scripted GOD SPEAR / GOD MACE ability damage.
     * Player targets receive 10 points through Minecraft's normal damage pipeline.
     * MAGIC is armour-independent, while absorption, Resistance, cancellation,
     * death handling and Totem of Undying activation remain native.
     * Non-player targets retain their configured damage.
     */
    public boolean applyAbilityDamage(Player owner, LivingEntity target, double amount) {
        if (owner == null || target == null || !owner.isOnline() || !target.isValid() || target.isDead()
                || target.isInvulnerable() || !plugin.getProtection().canTarget(owner, target)
                || shieldBlocks(owner, target)) return false;
        UUID ownerId = owner.getUniqueId();
        boolean alreadyInternal = internalDamage.contains(ownerId);
        internalDamage.add(ownerId);
        try {
            if (amount <= 0.0) return false;
            DamageSource source = DamageSource.builder(DamageType.MAGIC)
                    .withCausingEntity(owner)
                    .withDirectEntity(owner)
                    .build();
            double healthBefore = target.getHealth();
            double absorptionBefore = target.getAbsorptionAmount();
            boolean totemBefore = target instanceof Player victim
                    && (victim.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
                    || victim.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING);
            target.damage(amount, source);
            boolean totemConsumed = target instanceof Player victim && totemBefore
                    && victim.getInventory().getItemInMainHand().getType() != Material.TOTEM_OF_UNDYING
                    && victim.getInventory().getItemInOffHand().getType() != Material.TOTEM_OF_UNDYING;
            return target.isDead() || target.getHealth() < healthBefore
                    || target.getAbsorptionAmount() < absorptionBefore || totemConsumed;
        } finally {
            if (!alreadyInternal) internalDamage.remove(ownerId);
        }
    }

    /** Preserve the vanilla shield-facing arc while the MAGIC source bypasses armour. */
    private boolean shieldBlocks(Player owner, LivingEntity target) {
        if (!(target instanceof Player victim) || !victim.isBlocking()) return false;
        Vector facing = victim.getLocation().getDirection().setY(0);
        Vector towardAttacker = owner.getLocation().toVector()
                .subtract(victim.getLocation().toVector()).setY(0);
        if (facing.lengthSquared() < 1.0E-8 || towardAttacker.lengthSquared() < 1.0E-8) return true;
        return facing.normalize().dot(towardAttacker.normalize()) >= 0.5;
    }

    private void abilityDamage(Player owner, LivingEntity target, double amount) {
        applyAbilityDamage(owner, target, amount);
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
        UUID ownerId = player.getUniqueId();
        guards.put(ownerId, spawned);
        long duration = Math.max(1L, plugin.getConfig().getLong("mace.beyond-duration-seconds", 60)) * 20L;
        BukkitTask oldExpiry = guardExpiryTasks.remove(ownerId);
        if (oldExpiry != null) oldExpiry.cancel();
        BukkitTask oldTracker = guardTasks.remove(ownerId);
        if (oldTracker != null) oldTracker.cancel();
        guardExpiryTasks.put(ownerId, plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> removeGuards(ownerId), duration));
        guardTasks.put(ownerId, plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || !guards.containsKey(ownerId)) {
                BukkitTask tracker = guardTasks.remove(ownerId);
                if (tracker != null) tracker.cancel();
                return;
            }
            for (UUID uid : new ArrayList<>(guards.get(ownerId))) {
                Entity entity = Bukkit.getEntity(uid);
                if (!(entity instanceof IronGolem guard) || !guard.isValid()) continue;
                LivingEntity target = guard.getTarget();
                if (target == null || !plugin.getProtection().canTarget(player, target) || target.getWorld() != player.getWorld()) {
                    Player next = plugin.getServer().getOnlinePlayers().stream().filter(candidate -> candidate != player && candidate.getWorld() == player.getWorld()
                            && plugin.getProtection().canTarget(player, candidate)).min(Comparator.comparingDouble(candidate -> candidate.getLocation().distanceSquared(guard.getLocation()))).orElse(null);
                    guard.setTarget(next);
                }
            }
        }, 20L, 20L));
    }

    private void removeGuards(UUID owner) {
        BukkitTask tracker = guardTasks.remove(owner);
        if (tracker != null && !tracker.isCancelled()) tracker.cancel();
        BukkitTask expiry = guardExpiryTasks.remove(owner);
        if (expiry != null && !expiry.isCancelled()) expiry.cancel();
        List<UUID> list = guards.remove(owner);
        if (list != null) for (UUID uid : list) { Entity entity = Bukkit.getEntity(uid); if (entity != null) entity.remove(); }
    }
    public void releaseIfNotHeld(Player player) {
        if (holdsMace(player)) return;
        UUID owner = player.getUniqueId();
        stopAngelAura(owner);
        lowHealthTriggered.remove(owner);
        angelDebugTimes.remove(owner);
        removeOwnedDivineEffects(player);
        hitWindows.remove(owner);
        chains.remove(owner);
        lastHit.remove(owner);
        groundBreakerLock.remove(owner);
        removeGuards(owner);
    }

    private void removeOwnedDivineEffects(Player player) {
        UUID id = player.getUniqueId();
        Map<PotionEffectType, Integer> applied = grantedAmplifiers.remove(id);
        Map<PotionEffectType, Long> expiries = effectExpiries.remove(id);
        if (applied == null || expiries == null) return;
        long now = System.currentTimeMillis();
        for (var entry : applied.entrySet()) {
            PotionEffect current = player.getPotionEffect(entry.getKey());
            long expected = Math.max(0L, (expiries.getOrDefault(entry.getKey(), 0L) - now) / 50L);
            if (current != null && current.getAmplifier() == entry.getValue()
                    && current.getDuration() <= expected + 2L) player.removePotionEffect(entry.getKey());
        }
    }

    public void cleanupOwner(UUID owner) {
        hitWindows.remove(owner); chains.remove(owner); lastHit.remove(owner); groundBreakerLock.remove(owner); internalDamage.remove(owner); thunderTriggerLock.remove(owner); angelDebugTimes.remove(owner);
        stopAngelAura(owner); lowHealthTriggered.remove(owner);
        Player player = Bukkit.getPlayer(owner);
        if (player != null) removeOwnedDivineEffects(player);
        else { grantedAmplifiers.remove(owner); effectExpiries.remove(owner); }
        removeGuards(owner);
    }
    public void cleanup() {
        for (UUID owner : new HashSet<>(guards.keySet())) removeGuards(owner);
        for (Player player : Bukkit.getOnlinePlayers()) cleanupOwner(player.getUniqueId());
        for (UUID id : new HashSet<>(angelTasks.keySet())) stopAngelAura(id);
        guardTasks.values().forEach(BukkitTask::cancel); guardTasks.clear();
        guardExpiryTasks.values().forEach(BukkitTask::cancel); guardExpiryTasks.clear();
        hitWindows.clear(); chains.clear(); lastHit.clear(); groundBreakerLock.clear(); internalDamage.clear(); thunderTriggerLock.clear(); grantedAmplifiers.clear(); effectExpiries.clear(); angelGrantedAmplifiers.clear(); angelEffectExpiries.clear(); angelDebugTimes.clear(); angelKillProgress.clear(); angelActive.clear(); lowHealthTriggered.clear();
    }
}
