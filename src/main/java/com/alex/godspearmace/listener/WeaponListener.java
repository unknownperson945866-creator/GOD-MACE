package com.alex.godspearmace.listener;

import com.alex.godspearmace.GodSpearMacePlugin;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PlayerPickEntityEvent;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

public final class WeaponListener implements Listener {
    private final GodSpearMacePlugin plugin;
    private final Map<UUID, Long> spearSwing = new HashMap<>();
    private final Map<UUID, Double> fallPeaks = new HashMap<>();
    private final Map<UUID, Long> pendingAngelBeam = new HashMap<>();

    public WeaponListener(GodSpearMacePlugin plugin) { this.plugin=plugin; }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void interact(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player=event.getPlayer(); ItemStack item=event.getItem(); Action action=event.getAction();
        if (!plugin.getWeapons().isGodWeapon(item)) return;
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            if (plugin.getWeapons().isMace(item)) {
                event.setCancelled(true);
                if (player.isSneaking()) {
                    if (plugin.getCooldowns().ready(player.getUniqueId(), "mace_beyond")) plugin.getMaceAbilities().beyond(player);
                    else player.sendMessage("§cBeyond cooldown: "+plugin.getCooldowns().remaining(player.getUniqueId(), "mace_beyond")+"s");
                } else plugin.getMaceAbilities().windCharge(player);
            } else if (player.isSneaking()) {
                event.setCancelled(true); plugin.getSpearAbilities().shadow(player);
            }
        }
    }

    @EventHandler public void spearRelease(PlayerStopUsingItemEvent event) {
        if (plugin.getWeapons().isSpear(event.getItem())) plugin.getSpearAbilities().throwSpear(event.getPlayer(), event.getItem());
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void leftClick(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player=event.getPlayer(); ItemStack hand=player.getInventory().getItemInMainHand();
        if (plugin.getWeapons().isMace(hand)) {
            if (player.isSneaking() && plugin.maceEnabled("thunder-stick")) plugin.getMaceAbilities().thunderStick(player);
            return;
        }
        if (!plugin.getWeapons().isSpear(hand)) return;
        long now=System.currentTimeMillis(); long window=plugin.getConfig().getLong("spear.dash-combo-window-ticks",12)*50L;
        long previous=spearSwing.getOrDefault(player.getUniqueId(),0L);
        if (previous > 0 && now-previous <= window) {
            spearSwing.remove(player.getUniqueId());
            if (plugin.spearEnabled("thunder-dash")) plugin.getSpearAbilities().dash(player);
        } else {
            spearSwing.put(player.getUniqueId(),now);
            if (plugin.spearEnabled("lunge")) plugin.getSpearAbilities().lunge(player);
            plugin.getServer().getScheduler().runTaskLater(plugin,()->spearSwing.remove(player.getUniqueId(),now),window/50L+1);
        }
    }

    @EventHandler public void trackFall(PlayerMoveEvent event) {
        Player player=event.getPlayer();
        if (event.getTo()==null || event.getFrom().distanceSquared(event.getTo()) < 0.0001) return;
        UUID id=player.getUniqueId();
        if (!player.isOnGround()) {
            fallPeaks.merge(id,(double)player.getFallDistance(),Math::max);
        } else {
            double peak=fallPeaks.getOrDefault(id,(double)player.getFallDistance()); fallPeaks.remove(id);
            if (peak>=plugin.getConfig().getDouble("mace.angel-beam-fall-distance",15) && plugin.maceEnabled("angel-beam")) {
                long landedAt=System.currentTimeMillis();
                pendingAngelBeam.put(id,landedAt);
                long windowTicks=plugin.getConfig().getLong("mace.angel-beam-window-ticks",100);
                plugin.getServer().getScheduler().runTaskLater(plugin,()->pendingAngelBeam.remove(id,landedAt),windowTicks+1L);
            }
        }
    }

    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void windChargeDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof WindCharge charge && charge.getShooter() instanceof Player owner
                && !plugin.getProtection().canTarget(owner,event.getEntity())) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void maceDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || plugin.getMaceAbilities().isInternalDamage(player)) return;
        if (event.getFinalDamage() > 0 && plugin.getWeapons().isMace(player.getInventory().getItemInMainHand()) && plugin.getProtection().canTarget(player,event.getEntity())) {
            Long landedAt=pendingAngelBeam.get(player.getUniqueId());
            long beamWindow=plugin.getConfig().getLong("mace.angel-beam-window-ticks",100)*50L;
            if(landedAt!=null && System.currentTimeMillis()-landedAt<=beamWindow) {
                pendingAngelBeam.remove(player.getUniqueId());
                if(plugin.maceEnabled("angel-beam")) plugin.getMaceAbilities().angelBeam(player);
            } else if(landedAt!=null) pendingAngelBeam.remove(player.getUniqueId());
            plugin.getMaceAbilities().onSuccessfulHit(player,event);
        }
    }

    @EventHandler public void death(EntityDeathEvent event) {
        Player killer=event.getEntity().getKiller(); if (killer==null || !plugin.getProtection().canTarget(killer,event.getEntity())) return;
        if (plugin.getWeapons().isMace(killer.getInventory().getItemInMainHand())) plugin.getMaceAbilities().healKill(killer);
        if ((plugin.getWeapons().isSpear(killer.getInventory().getItemInMainHand()) || plugin.getSpearAbilities().isThrowing(killer.getUniqueId())) && plugin.spearEnabled("lunge")) plugin.getSpearAbilities().onKill(killer);
    }
    @EventHandler public void join(PlayerJoinEvent event) { plugin.getAuraManager().start(event.getPlayer()); if(plugin.getConfig().getBoolean("resource-pack.send-on-join",true))plugin.getPackServer().send(event.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent event) {
        UUID id=event.getPlayer().getUniqueId(); plugin.getAuraManager().stop(id); plugin.getMaceAbilities().cleanupOwner(id); plugin.getSpearAbilities().clearPlayer(id); plugin.getCooldowns().clear(id); spearSwing.remove(id); fallPeaks.remove(id); pendingAngelBeam.remove(id);
    }
    @EventHandler public void deathPlayer(PlayerDeathEvent event) { plugin.getAuraManager().stop(event.getEntity().getUniqueId()); plugin.getSpearAbilities().clearPlayer(event.getEntity().getUniqueId()); }
    @EventHandler public void world(PlayerChangedWorldEvent event) { plugin.getSpearAbilities().clearPlayer(event.getPlayer().getUniqueId()); plugin.getAuraManager().stop(event.getPlayer().getUniqueId()); plugin.getAuraManager().start(event.getPlayer()); }
    @EventHandler public void saturation(PlayerItemHeldEvent event) {
        plugin.getServer().getScheduler().runTaskLater(plugin,()->{Player player=event.getPlayer();
            if(plugin.getWeapons().isGodWeapon(player.getInventory().getItemInMainHand())||plugin.getWeapons().isGodWeapon(player.getInventory().getItemInOffHand())){player.setFoodLevel(20);player.setSaturation(20);plugin.getAuraManager().start(player);}else plugin.getAuraManager().stop(player.getUniqueId());
        },1L);
    }

    private boolean alreadyHas(Player player,String identity,Inventory exceptInventory,int exceptSlot) {
        for(int slot=0;slot<player.getInventory().getSize();slot++) {
            if(exceptInventory==player.getInventory() && slot==exceptSlot) continue;
            if(identity.equals(plugin.getWeapons().identity(player.getInventory().getItem(slot)))) return true;
        }
        return false;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void inventoryClick(InventoryClickEvent event) {
        if(!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack current=event.getCurrentItem(),cursor=event.getCursor();
        if(event.getAction()==InventoryAction.CLONE_STACK && plugin.getWeapons().isGodWeapon(current)){event.setCancelled(true);return;}
        if(event.getClick()==ClickType.SWAP_OFFHAND) {
            String held=plugin.getWeapons().identity(current),off=plugin.getWeapons().identity(player.getInventory().getItemInOffHand());
            if(held!=null && held.equals(off)){event.setCancelled(true);return;}
            if(held!=null && event.getClickedInventory()!=player.getInventory() && alreadyHas(player,held,null,-1)){event.setCancelled(true);return;}
        }
        if(event.getAction()==InventoryAction.COLLECT_TO_CURSOR && plugin.getWeapons().isGodWeapon(cursor)) { event.setCancelled(true); return; }
        if(event.getHotbarButton()>=0 && plugin.getWeapons().isGodWeapon(current)) {
            String incoming=plugin.getWeapons().identity(current);
            if(alreadyHas(player,incoming,player.getInventory(),event.getHotbarButton())) { event.setCancelled(true); return; }
        }
        if(event.getClickedInventory()==player.getInventory()) {
            String incoming=plugin.getWeapons().identity(cursor);
            if(incoming!=null && alreadyHas(player,incoming,player.getInventory(),event.getSlot())) {event.setCancelled(true);return;}
            if(event.getHotbarButton()>=0) {
                String hotbar=plugin.getWeapons().identity(player.getInventory().getItem(event.getHotbarButton()));
                if(hotbar!=null && alreadyHas(player,hotbar,player.getInventory(),event.getHotbarButton()) && !hotbar.equals(plugin.getWeapons().identity(current))) {event.setCancelled(true);return;}
            }
        } else if(cursor!=null && plugin.getWeapons().isGodWeapon(cursor)) {
            String id=plugin.getWeapons().identity(cursor);
            if(alreadyHas(player,id,null,-1)){event.setCancelled(true);return;}
        }
        if(event.isShiftClick() && plugin.getWeapons().isGodWeapon(current) && event.getClickedInventory()!=player.getInventory()) {
            String id=plugin.getWeapons().identity(current);
            if(alreadyHas(player,id,null,-1)){event.setCancelled(true);return;}
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void inventoryDrag(InventoryDragEvent event) {
        if(!(event.getWhoClicked() instanceof Player player))return;
        String id=plugin.getWeapons().identity(event.getOldCursor()); if(id==null)return;
        for(int raw:event.getRawSlots()) {
            if(raw<event.getView().getTopInventory().getSize()) continue;
            int slot=event.getView().convertSlot(raw);
            if(alreadyHas(player,id,player.getInventory(),slot)){event.setCancelled(true);return;}
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pickup(EntityPickupItemEvent event) {
        if(event.getItem().getPersistentDataContainer().has(new NamespacedKey(plugin,"spear_throw_owner"),PersistentDataType.STRING)){event.setCancelled(true);return;}
        if(!(event.getEntity() instanceof Player player)) { if(plugin.getWeapons().isGodWeapon(event.getItem().getItemStack())) event.setCancelled(true); return; }
        String id=plugin.getWeapons().identity(event.getItem().getItemStack());
        if(id!=null && alreadyHas(player,id,null,-1)) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pickEntity(PlayerPickEntityEvent event) {
        if (plugin.getWeapons().isGodWeapon(event.getEntity().getPickItemStack())) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hopperPickup(InventoryPickupItemEvent event) {
        if (event.getItem().getPersistentDataContainer().has(new NamespacedKey(plugin,"spear_throw_owner"),PersistentDataType.STRING)) { event.setCancelled(true); return; }
        String id=plugin.getWeapons().identity(event.getItem().getItemStack());
        if(id!=null) for(ItemStack existing:event.getInventory().getContents()) if(id.equals(plugin.getWeapons().identity(existing))) { event.setCancelled(true); return; }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hopperMove(InventoryMoveItemEvent event) {
        if(!plugin.getWeapons().isGodWeapon(event.getItem()))return;
        String id=plugin.getWeapons().identity(event.getItem());
        for(ItemStack stack:event.getDestination().getContents()) if(id.equals(plugin.getWeapons().identity(stack))){event.setCancelled(true);return;}
    }
    @EventHandler(ignoreCancelled=true) public void blockDamage(org.bukkit.event.block.BlockDamageEvent event) {
        if(event.getPlayer().isSneaking() && plugin.getWeapons().isMace(event.getPlayer().getInventory().getItemInMainHand()) && plugin.maceEnabled("thunder-stick")) event.setCancelled(true);
    }
    @EventHandler public void swapHands(PlayerSwapHandItemsEvent event) {
        String main=plugin.getWeapons().identity(event.getMainHandItem()),off=plugin.getWeapons().identity(event.getOffHandItem());
        if(main!=null && main.equals(off))event.setCancelled(true);
    }
    @EventHandler public void guardTarget(EntityTargetLivingEntityEvent event) {
        String raw=event.getEntity().getPersistentDataContainer().get(new NamespacedKey(plugin,"guard_owner"),PersistentDataType.STRING);
        if(raw==null)return;
        try { Player owner=plugin.getServer().getPlayer(UUID.fromString(raw)); if(owner==null || event.getTarget()==null || !plugin.getProtection().canTarget(owner,event.getTarget()))event.setCancelled(true); }
        catch(IllegalArgumentException ex){event.setCancelled(true);}
    }
    @EventHandler(ignoreCancelled=true) public void shadowBreak(BlockBreakEvent event) { plugin.getSpearAbilities().markShadowModified(event.getBlock().getLocation()); }
    @EventHandler(ignoreCancelled=true) public void shadowPlace(BlockPlaceEvent event) { plugin.getSpearAbilities().markShadowModified(event.getBlockPlaced().getLocation()); }
    @EventHandler public void craft(PrepareItemCraftEvent event) { for(ItemStack item:event.getInventory().getMatrix())if(plugin.getWeapons().isGodWeapon(item)){event.getInventory().setResult(null);return;} }
}
