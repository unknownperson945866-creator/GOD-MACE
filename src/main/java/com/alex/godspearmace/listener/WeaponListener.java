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
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.block.BlockState;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

public final class WeaponListener implements Listener {
    private final GodSpearMacePlugin plugin;
    private final Map<UUID, Long> spearSwing = new HashMap<>();

    public WeaponListener(GodSpearMacePlugin plugin) { this.plugin=plugin; }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void interact(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player=event.getPlayer(); ItemStack item=event.getItem(); Action action=event.getAction();
        if (plugin.getWeapons().isMace(item)) plugin.getWeapons().migratePlayerInventory(player);
        if (!plugin.getWeapons().isGodWeapon(item)) return;
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            if (plugin.getWeapons().isMace(item)) {
                event.setCancelled(true);
                if (player.isSneaking()) {
                    if (plugin.getCooldowns().ready(player.getUniqueId(), "mace_beyond")) plugin.getMaceAbilities().beyond(player);
                    else player.sendMessage("§cBeyond cooldown: "+plugin.getCooldowns().remaining(player.getUniqueId(), "mace_beyond")+"s");
                } else plugin.getMaceAbilities().windCharge(player);
            } else if (player.isSneaking()) {
                event.setCancelled(true);
                plugin.getSpearAbilities().shadow(player);
            }
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void leftClick(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player=event.getPlayer(); ItemStack hand=player.getInventory().getItemInMainHand();
        if (plugin.getWeapons().isMace(hand)) return;
        if (!plugin.getWeapons().isSpear(hand)) return;
        if (player.isSneaking()) {
            spearSwing.remove(player.getUniqueId());
            event.setCancelled(true);
            plugin.getSpearAbilities().spearShower(player);
            return;
        }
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

    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void windChargeDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof WindCharge charge && charge.getShooter() instanceof Player owner
                && !plugin.getProtection().canTarget(owner,event.getEntity())) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void maceDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || plugin.getMaceAbilities().isInternalDamage(player)) return;
        plugin.getWeapons().migratePlayerInventory(player);
        if (event.getFinalDamage() <= 0 || !plugin.getWeapons().isMace(player.getInventory().getItemInMainHand())
                || !plugin.getProtection().canTarget(player,event.getEntity())) return;
        plugin.getMaceAbilities().onSuccessfulHit(player,event);

        // One configured eligible LivingEntity must actually lose at least 10 health.
        if (!(event.getEntity() instanceof LivingEntity victim)
                || !plugin.maceEnabled("thunder-stick")
                || !plugin.getConfig().getBoolean("mace.thunder-stick-enabled", true)
                || !plugin.getMaceAbilities().isThunderStickEligible(victim)) return;
        double healthBefore = victim.getHealth();
        // Paper's final damage already includes its ABSORPTION modifier.
        // Subtracting absorption again would undercount the qualifying health loss.
        double expectedHealthDamage = Math.min(healthBefore, event.getFinalDamage());
        if (expectedHealthDamage < 10.0) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.isDead()) return;
            boolean victimDied = victim.isDead();
            if ((!victim.isValid() && !victimDied)
                    || (!victimDied && (!plugin.getProtection().canTarget(player, victim)
                    || !plugin.getMaceAbilities().isThunderStickEligible(victim)))) return;
            double healthAfter = victimDied ? 0.0 : victim.getHealth();
            double actualHealthDamage = Math.max(0.0, healthBefore - healthAfter);
            if (actualHealthDamage >= 10.0) plugin.getMaceAbilities().thunderStick(player);
        });
    }

    @EventHandler public void death(EntityDeathEvent event) {
        Player killer=event.getEntity().getKiller(); if (killer==null || !plugin.getProtection().canTarget(killer,event.getEntity())) return;
        if (plugin.getWeapons().isMace(killer.getInventory().getItemInMainHand())) {
            plugin.getMaceAbilities().healKill(killer);

        }
        if (event.getEntity() instanceof Player && (plugin.getWeapons().isMace(killer.getInventory().getItemInMainHand()) || plugin.getWeapons().isMace(killer.getInventory().getItemInOffHand()))) plugin.getMaceAbilities().onEligiblePlayerKill(killer);
        if ((plugin.getWeapons().isSpear(killer.getInventory().getItemInMainHand()) || plugin.getWeapons().isSpear(killer.getInventory().getItemInOffHand())) && plugin.spearEnabled("lunge")) plugin.getSpearAbilities().onKill(killer);
    }
    @EventHandler public void join(PlayerJoinEvent event) {
        plugin.getWeapons().migratePlayerInventory(event.getPlayer());
        plugin.getAuraManager().start(event.getPlayer());
        if(plugin.getConfig().getBoolean("resource-pack.send-on-join",true))plugin.getPackServer().send(event.getPlayer());
    }

    private void refreshHeldWeaponState(Player player) {
        if (player == null || !player.isOnline()) return;
        boolean mace = plugin.getWeapons().isMace(player.getInventory().getItemInMainHand())
                || plugin.getWeapons().isMace(player.getInventory().getItemInOffHand());
        boolean spear = plugin.getWeapons().isSpear(player.getInventory().getItemInMainHand())
                || plugin.getWeapons().isSpear(player.getInventory().getItemInOffHand());
        if (!mace) plugin.getMaceAbilities().releaseIfNotHeld(player);
        if (!spear) plugin.getSpearAbilities().releaseIfNotHeld(player);
        if (mace || spear) plugin.getAuraManager().start(player);
        else plugin.getAuraManager().stop(player.getUniqueId());
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        UUID id=event.getPlayer().getUniqueId();
        plugin.getAuraManager().stop(id);
        plugin.getMaceAbilities().cleanupOwner(id);
        plugin.getSpearAbilities().clearPlayer(id);
        plugin.getCooldowns().clear(id);
        spearSwing.remove(id);
    }
    @EventHandler public void deathPlayer(PlayerDeathEvent event) {
        UUID id=event.getEntity().getUniqueId();
        plugin.getAuraManager().stop(id);
        plugin.getMaceAbilities().cleanupOwner(id);
        plugin.getSpearAbilities().clearPlayer(id, event.getDrops());
    }
    @EventHandler public void world(PlayerChangedWorldEvent event) {
        UUID id=event.getPlayer().getUniqueId();
        plugin.getMaceAbilities().cleanupOwner(id);
        plugin.getSpearAbilities().clearPlayer(id);
        plugin.getAuraManager().stop(id);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> refreshHeldWeaponState(event.getPlayer()), 1L);
    }
    @EventHandler public void heldSlot(PlayerItemHeldEvent event) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            plugin.getWeapons().migratePlayerInventory(event.getPlayer());
            refreshHeldWeaponState(event.getPlayer());
        }, 1L);
    }
    @EventHandler public void dropWeapon(PlayerDropItemEvent event) {
        Item dropped = event.getItemDrop();
        ItemStack stack = dropped.getItemStack();
        if (!plugin.getWeapons().isGodWeapon(stack)) return;
        if (plugin.getWeapons().ensureWindBurst(stack)) dropped.setItemStack(stack);
        // Do not cancel or remove the drop. The next tick sees the post-drop hands.
        plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> refreshHeldWeaponState(event.getPlayer()), 1L);
    }
    @EventHandler public void spawnWeaponItem(ItemSpawnEvent event) {
        Item dropped = event.getEntity();
        ItemStack stack = dropped.getItemStack();
        if (plugin.getWeapons().ensureWindBurst(stack)) dropped.setItemStack(stack);
    }
    @EventHandler public void openContainer(InventoryOpenEvent event) {
        Inventory inventory = event.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (plugin.getWeapons().ensureWindBurst(stack)) inventory.setItem(slot, stack);
        }
    }

    @EventHandler public void migrateLoadedChunk(ChunkLoadEvent event) {
        for (Entity entity : event.getChunk().getEntities()) {
            if (!(entity instanceof Item dropped)) continue;
            ItemStack stack = dropped.getItemStack();
            if (plugin.getWeapons().ensureWindBurst(stack)) dropped.setItemStack(stack);
        }
        for (BlockState state : event.getChunk().getTileEntities()) {
            if (!(state instanceof InventoryHolder holder)) continue;
            Inventory inventory = holder.getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (plugin.getWeapons().ensureWindBurst(stack)) inventory.setItem(slot, stack);
            }
        }
    }

    private boolean alreadyHas(Player player, String identity, Inventory exceptInventory, int exceptSlot) {
        if (identity == null) return false;
        for (Inventory inventory : List.of(player.getInventory(), player.getEnderChest())) {
            boolean sameSourceInventory = inventory == exceptInventory
                    || (exceptInventory != null && inventory.getType() == exceptInventory.getType()
                    && (inventory.getType() == InventoryType.PLAYER || inventory.getType() == InventoryType.ENDER_CHEST));
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                if (sameSourceInventory && slot == exceptSlot) continue;
                if (identity.equals(plugin.getWeapons().identity(inventory.getItem(slot)))) return true;
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        return identity.equals(plugin.getWeapons().identity(offhand));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void inventoryClick(InventoryClickEvent event) {
        if(!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack current=event.getCurrentItem(),cursor=event.getCursor();
        if (plugin.getWeapons().ensureWindBurst(current)) event.setCurrentItem(current);
        if (plugin.getWeapons().ensureWindBurst(cursor)) event.setCursor(cursor);
        if(event.getAction()==InventoryAction.CLONE_STACK && plugin.getWeapons().isGodWeapon(current)){event.setCancelled(true);return;}
        if (event.isShiftClick() && event.getClickedInventory() == player.getInventory()
                && plugin.getWeapons().isGodWeapon(current)
                && alreadyHas(player, plugin.getWeapons().identity(current), player.getInventory(), event.getSlot())) {
            event.setCancelled(true);
            return;
        }
        // Picking a weapon out of a chest/ender chest onto the cursor must not
        // create a second copy when the player already has that weapon.
        if (plugin.getWeapons().isGodWeapon(current) && event.getClickedInventory() != player.getInventory()) {
            Inventory source = event.getClickedInventory();
            int sourceSlot = event.getSlot();
            if (alreadyHas(player, plugin.getWeapons().identity(current), source, sourceSlot)) {
                event.setCancelled(true);
                return;
            }
        }
        if(event.getClick()==ClickType.SWAP_OFFHAND) {
            String held=plugin.getWeapons().identity(current),off=plugin.getWeapons().identity(player.getInventory().getItemInOffHand());
            if(held!=null && held.equals(off)){event.setCancelled(true);return;}
        }
        if(event.getAction()==InventoryAction.COLLECT_TO_CURSOR && plugin.getWeapons().isGodWeapon(cursor)) { event.setCancelled(true); return; }
        if(event.getHotbarButton()>=0 && plugin.getWeapons().isGodWeapon(current)) {
            String incoming=plugin.getWeapons().identity(current);
            ItemStack hotbarTarget = player.getInventory().getItem(event.getHotbarButton());
            if(incoming.equals(plugin.getWeapons().identity(hotbarTarget))) { event.setCancelled(true); return; }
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
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            plugin.getWeapons().migratePlayerInventory(player);
            refreshHeldWeaponState(player);
        }, 1L);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void inventoryDrag(InventoryDragEvent event) {
        if(!(event.getWhoClicked() instanceof Player player))return;
        String id=plugin.getWeapons().identity(event.getOldCursor()); if(id==null)return;
        if (alreadyHas(player, id, null, -1)) { event.setCancelled(true); return; }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> refreshHeldWeaponState(player), 1L);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pickup(EntityPickupItemEvent event) {
        ItemStack picked = event.getItem().getItemStack();
        if (plugin.getWeapons().ensureWindBurst(picked)) event.getItem().setItemStack(picked);
        if(!(event.getEntity() instanceof Player player)) { if(plugin.getWeapons().isGodWeapon(picked)) event.setCancelled(true); return; }
        String id=plugin.getWeapons().identity(picked);
        if(id!=null && alreadyHas(player,id,null,-1)) event.setCancelled(true);
        if (!event.isCancelled()) plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            plugin.getWeapons().migratePlayerInventory(player);
            refreshHeldWeaponState(player);
        }, 1L);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pickEntity(PlayerPickEntityEvent event) {
        if (plugin.getWeapons().isGodWeapon(event.getEntity().getPickItemStack())) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hopperPickup(InventoryPickupItemEvent event) {
        ItemStack picked = event.getItem().getItemStack();
        if (plugin.getWeapons().ensureWindBurst(picked)) event.getItem().setItemStack(picked);
        String id=plugin.getWeapons().identity(picked);
        if(id!=null) for(ItemStack existing:event.getInventory().getContents()) if(id.equals(plugin.getWeapons().identity(existing))) { event.setCancelled(true); return; }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hopperMove(InventoryMoveItemEvent event) {
        if(!plugin.getWeapons().isGodWeapon(event.getItem()))return;
        String id=plugin.getWeapons().identity(event.getItem());
        for(ItemStack stack:event.getDestination().getContents()) if(id.equals(plugin.getWeapons().identity(stack))){event.setCancelled(true);return;}
    }
    @EventHandler public void swapHands(PlayerSwapHandItemsEvent event) {
        String main=plugin.getWeapons().identity(event.getMainHandItem()),off=plugin.getWeapons().identity(event.getOffHandItem());
        if(main!=null && main.equals(off))event.setCancelled(true);
        plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> refreshHeldWeaponState(event.getPlayer()), 1L);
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
