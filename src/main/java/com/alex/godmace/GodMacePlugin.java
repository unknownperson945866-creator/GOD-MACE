package com.alex.godmace;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class GodMacePlugin extends JavaPlugin {
    private NamespacedKey godMaceKey;

    @Override
    public void onEnable() {
        godMaceKey = new NamespacedKey(this, "god_mace");
        getLogger().info("GOD-MACE enabled. Ability modules are being built.");
    }

    @Override
    public void onDisable() {
        getLogger().info("GOD-MACE disabled.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("godmace")) {
            return false;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only a player can receive the GOD MACE.");
            return true;
        }

        if (!player.hasPermission("godmace.admin")) {
            player.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }

        ItemStack weapon = createGodMace();
        var leftovers = player.getInventory().addItem(weapon);
        leftovers.values().forEach(item ->
                player.getWorld().dropItemNaturally(player.getLocation(), item));

        player.sendMessage(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "GOD MACE"
                + ChatColor.LIGHT_PURPLE + " has been given to you.");
        return true;
    }

    private ItemStack createGodMace() {
        ItemStack mace = new ItemStack(Material.MACE);
        ItemMeta meta = mace.getItemMeta();

        meta.setDisplayName(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "GOD MACE");
        meta.setLore(List.of(
                ChatColor.DARK_PURPLE + "A weapon beyond the ordinary.",
                ChatColor.GRAY + "Ability system: under development"
        ));
        meta.getPersistentDataContainer().set(godMaceKey, PersistentDataType.BYTE, (byte) 1);

        mace.setItemMeta(meta);
        return mace;
    }

    public boolean isGodMace(ItemStack item) {
        if (item == null || item.getType() != Material.MACE || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(godMaceKey, PersistentDataType.BYTE);
    }
}
