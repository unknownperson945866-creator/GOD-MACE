package com.alex.godspearmace.protection;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.entity.*;
import org.bukkit.scoreboard.Team;
import java.util.*;

public final class TargetProtection {
    private final GodSpearMacePlugin plugin;
    public TargetProtection(GodSpearMacePlugin plugin) { this.plugin = plugin; }
    public boolean canTarget(Player owner, Entity target) {
        if (target == owner) return false;
        String guardOwner = target.getPersistentDataContainer().get(new org.bukkit.NamespacedKey(plugin, "guard_owner"), org.bukkit.persistence.PersistentDataType.STRING);
        if (guardOwner != null && guardOwner.equals(owner.getUniqueId().toString())) return false;
        if (target instanceof Tameable tameable) {
            AnimalTamer petOwner = tameable.getOwner();
            if (petOwner != null && petOwner.getUniqueId().equals(owner.getUniqueId())) return false;
        }
        var c = plugin.getConfig();
        if (target instanceof Player p) {
            if (!c.getBoolean("general.target-players", true) || p.getUniqueId().equals(owner.getUniqueId())) return false;
            if (c.getBoolean("general.protect-scoreboard-teammates", true)) {
                Team a = owner.getScoreboard().getEntryTeam(owner.getName());
                Team b = p.getScoreboard().getEntryTeam(p.getName());
                if (a != null && b != null && a.getName().equals(b.getName())) return false;
            }
            Team targetTeam = p.getScoreboard().getEntryTeam(p.getName());
            if (targetTeam != null && c.getStringList("general.protect-team-names").contains(targetTeam.getName())) return false;
            if (p.isInvulnerable() && c.getBoolean("general.protect-invulnerable-players", true)) return false;
        } else if (target instanceof ArmorStand) {
            if (!c.getBoolean("general.target-armor-stands", false)) return false;
        } else if (target instanceof Animals) {
            if (!c.getBoolean("general.target-animals", false)) return false;
            if (target instanceof Tameable tameable && c.getBoolean("general.protect-tamed-animals", true) && tameable.isTamed()) return false;
        } else if (target instanceof Monster) {
            if (!c.getBoolean("general.target-monsters", true) || !c.getBoolean("general.target-mobs", true)) return false;
        } else if (target instanceof Mob) {
            if (!c.getBoolean("general.target-mobs", true)) return false;
        } else return false;
        String type = target.getType().name();
        List<String> white = c.getStringList("general.target-whitelist");
        List<String> black = c.getStringList("general.target-blacklist");
        if (!white.isEmpty() && !white.contains(type)) return false;
        return !black.contains(type);
    }
    public List<LivingEntity> nearby(Player owner, double radius) {
        return owner.getNearbyEntities(radius, radius, radius).stream().filter(e -> e instanceof LivingEntity && e.isValid() && !e.isDead() && canTarget(owner, e))
                .map(e -> (LivingEntity)e).filter(e -> e.getLocation().distanceSquared(owner.getLocation()) <= radius*radius).toList();
    }
}
