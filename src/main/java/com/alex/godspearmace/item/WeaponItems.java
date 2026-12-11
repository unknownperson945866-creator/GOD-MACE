package com.alex.godspearmace.item;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.Material;
import org.bukkit.Chunk;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class WeaponItems {
    private final GodSpearMacePlugin plugin;
    private final NamespacedKey idKey;
    private final Set<UUID> runtimeLoggedPlayers = new HashSet<>();
    public WeaponItems(GodSpearMacePlugin plugin) {
        this.plugin = plugin;
        idKey = new NamespacedKey(plugin, "god_weapon_id");
    }
    public ItemStack createMace() { return create(Material.MACE, "§6§lGOD MACE", "god_mace"); }
    public ItemStack createSpear() { return create(Material.NETHERITE_SPEAR, "§c§lGOD SPEAR", "god_spear"); }
    private ItemStack create(Material material, String name, String id) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name); meta.setItemModel(new NamespacedKey("godspearmace", id)); meta.setUnbreakable(true); meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
        if (id.equals("god_mace")) {
            meta.addEnchant(Enchantment.WIND_BURST, 2, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            meta.setEnchantmentGlintOverride(false);
        }
        meta.setLore(id.equals("god_spear") ? java.util.List.of("§7A legendary weapon", "§cShift + Left Click: Spear Shower", "§7Giant centre spear + 15/30 falling spears", "§7Right Click: No ability", "§7Shift + Right Click: Shadow", "§7Normal Left Click: Lunge / Double Lunge", "§8Identity: " + id) : java.util.List.of("§7A legendary weapon", "§8Identity: " + id)); item.setItemMeta(meta); return item;
    }
    /**
     * Adds the native Wind Burst II enchantment to an already-identified GOD MACE.
     * Only the enchantment is changed; the item's PDC identity, model, lore and all
     * unrelated metadata are retained.
     */
    public boolean ensureWindBurst(ItemStack item) {
        if (item == null || item.getType() != Material.MACE || !"god_mace".equals(identity(item))) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        boolean changed = false;
        if (meta.getEnchantLevel(Enchantment.WIND_BURST) != 2) {
            meta.removeEnchant(Enchantment.WIND_BURST);
            meta.addEnchant(Enchantment.WIND_BURST, 2, true);
            changed = true;
        }
        if (!meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS)) {
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            changed = true;
        }
        if (!meta.hasEnchantmentGlintOverride() || meta.getEnchantmentGlintOverride()) {
            meta.setEnchantmentGlintOverride(false);
            changed = true;
        }
        if (changed) item.setItemMeta(meta);
        return changed;
    }

    /**
     * One-time migration for already-issued weapons in a player's inventory.
     * Also logs the actual runtime ItemStack material, enchantment key and level.
     */
    public void migratePlayerInventory(Player player) {
        if (player == null || !player.isOnline()) return;
        PlayerInventory inventory = player.getInventory();
        int migrated = 0;
        ItemStack observed = null;

        ItemStack[] storage = inventory.getStorageContents();
        int beforeStorage = migrated;
        for (ItemStack stack : storage) {
            if (!isMace(stack)) continue;
            if (observed == null) observed = stack;
            if (ensureWindBurst(stack)) migrated++;
        }
        if (migrated > beforeStorage) inventory.setStorageContents(storage);

        ItemStack[] armor = inventory.getArmorContents();
        int beforeArmor = migrated;
        for (ItemStack stack : armor) {
            if (!isMace(stack)) continue;
            if (observed == null) observed = stack;
            if (ensureWindBurst(stack)) migrated++;
        }
        if (migrated > beforeArmor) inventory.setArmorContents(armor);

        ItemStack offhand = inventory.getItemInOffHand();
        if (isMace(offhand)) {
            if (observed == null) observed = offhand;
            if (ensureWindBurst(offhand)) {
                migrated++;
                inventory.setItemInOffHand(offhand);
            }
        }

        ItemStack cursor = player.getItemOnCursor();
        if (isMace(cursor)) {
            if (observed == null) observed = cursor;
            if (ensureWindBurst(cursor)) {
                migrated++;
                player.setItemOnCursor(cursor);
            }
        }

        Inventory enderChest = player.getEnderChest();
        for (int slot = 0; slot < enderChest.getSize(); slot++) {
            ItemStack stack = enderChest.getItem(slot);
            if (isMace(stack)) {
                if (observed == null) observed = stack;
                if (ensureWindBurst(stack)) {
                    enderChest.setItem(slot, stack);
                    migrated++;
                }
            }
        }

        if (observed != null && runtimeLoggedPlayers.add(player.getUniqueId())) {
            ItemStack held = inventory.getItemInMainHand();
            if (!isMace(held)) held = observed;
            ItemMeta meta = held.getItemMeta();
            plugin.getLogger().info("GOD MACE runtime verification: player=" + player.getName()
                    + ", material=" + held.getType()
                    + ", enchantment=" + Enchantment.WIND_BURST.getKey()
                    + ", level=" + (meta == null ? 0 : meta.getEnchantLevel(Enchantment.WIND_BURST))
                    + ", migrated-items=" + migrated);
        }
    }

    /** Idempotently migrate legacy Maces in already-loaded world containers and item entities. */
    public void migrateLoadedChunk(Chunk chunk) {
        if (chunk == null) return;
        for (Entity entity : chunk.getEntities()) {
            if (!(entity instanceof Item dropped)) continue;
            ItemStack stack = dropped.getItemStack();
            if (ensureWindBurst(stack)) dropped.setItemStack(stack);
        }
        for (BlockState state : chunk.getTileEntities()) {
            if (!(state instanceof InventoryHolder holder)) continue;
            org.bukkit.inventory.Inventory inventory = holder.getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (ensureWindBurst(stack)) inventory.setItem(slot, stack);
            }
        }
    }

    public String identity(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
    }
    public boolean isMace(ItemStack item) {
        return item != null && item.getType() == Material.MACE && "god_mace".equals(identity(item));
    }
    public boolean isSpear(ItemStack item) {
        return item != null && item.getType() == Material.NETHERITE_SPEAR && "god_spear".equals(identity(item));
    }
    public boolean isGodWeapon(ItemStack item) { return isMace(item) || isSpear(item); }
}
