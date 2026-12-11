package com.alex.godspearmace.item;

import com.alex.godspearmace.GodSpearMacePlugin;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.persistence.PersistentDataType;

public final class WeaponItems {
    private final NamespacedKey idKey;
    public WeaponItems(GodSpearMacePlugin plugin) { idKey = new NamespacedKey(plugin, "god_weapon_id"); }
    public ItemStack createMace() { return create(Material.MACE, "§6§lGOD MACE", "god_mace"); }
    public ItemStack createSpear() { return create(Material.NETHERITE_SPEAR, "§c§lGOD SPEAR", "god_spear"); }
    private ItemStack create(Material material, String name, String id) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name); meta.setItemModel(new NamespacedKey("godspearmace", id)); meta.setUnbreakable(true); meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
        if (id.equals("god_mace")) meta.addEnchant(Enchantment.WIND_BURST, 2, true);
        meta.setLore(id.equals("god_spear") ? java.util.List.of("§7A legendary weapon", "§cShift + Left Click: Spear Shower", "§7Giant centre spear + 12 falling spears", "§7Right Click: No ability", "§7Shift + Right Click: Shadow", "§7Normal Left Click: Lunge / Double Lunge", "§8Identity: " + id) : java.util.List.of("§7A legendary weapon", "§8Identity: " + id)); item.setItemMeta(meta); return item;
    }
    public String identity(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
    }
    public boolean isMace(ItemStack item) { return "god_mace".equals(identity(item)); }
    public boolean isSpear(ItemStack item) { return "god_spear".equals(identity(item)); }
    public boolean isGodWeapon(ItemStack item) { return isMace(item) || isSpear(item); }
}
