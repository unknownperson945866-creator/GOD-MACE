package com.alex.godspearmace.gui;
import com.alex.godspearmace.*; import org.bukkit.*; import org.bukkit.entity.Player; import org.bukkit.event.*; import org.bukkit.event.inventory.*; import org.bukkit.inventory.*; import org.bukkit.inventory.meta.ItemMeta;
public final class WeaponGui implements Listener {
 private final GodSpearMacePlugin plugin; private final String title; private final int size,maceSlot,spearSlot;
 public WeaponGui(GodSpearMacePlugin p){plugin=p;var cfg=org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(new java.io.File(p.getDataFolder(),"gui.yml"));title=org.bukkit.ChatColor.translateAlternateColorCodes('&',cfg.getString("title","&0✦ GOD WEAPONS ✦"));size=Math.max(9,Math.min(54,cfg.getInt("size",27)));maceSlot=cfg.getInt("mace-slot",11);spearSlot=cfg.getInt("spear-slot",15);}
 public void open(Player p){Inventory inv=Bukkit.createInventory(null,size,title);if(maceSlot>=0&&maceSlot<size)inv.setItem(maceSlot,plugin.getWeapons().createMace());if(spearSlot>=0&&spearSlot<size)inv.setItem(spearSlot,plugin.getWeapons().createSpear());ItemStack glass=new ItemStack(Material.BLACK_STAINED_GLASS_PANE);ItemMeta m=glass.getItemMeta();m.setDisplayName(" ");glass.setItemMeta(m);for(int i=0;i<Math.min(27,size);i++)if(inv.getItem(i)==null)inv.setItem(i,glass);p.openInventory(inv);}
 @EventHandler public void click(InventoryClickEvent e){if(!title.equals(e.getView().getTitle()))return;e.setCancelled(true);if(!(e.getWhoClicked() instanceof Player p)||e.getClickedInventory()==null||e.getClickedInventory()!=e.getView().getTopInventory())return;ItemStack clicked=e.getCurrentItem();if(plugin.getWeapons().isMace(clicked)&&p.hasPermission("godmace.admin"))give(p,plugin.getWeapons().createMace());else if(plugin.getWeapons().isSpear(clicked)&&p.hasPermission("godspear.admin"))give(p,plugin.getWeapons().createSpear());p.closeInventory();}
 @EventHandler public void drag(InventoryDragEvent e){if(title.equals(e.getView().getTitle()))e.setCancelled(true);}
 private void give(Player p,ItemStack item){
  String identity=plugin.getWeapons().identity(item);
  if(plugin.getSpearAbilities().hasEscrowedWeapon(p.getUniqueId(), identity)){p.sendMessage("§cYou already have this weapon temporarily in use.");return;}
  for(ItemStack existing:p.getInventory().getContents())if(identity!=null&&identity.equals(plugin.getWeapons().identity(existing))){p.sendMessage("§cYou already have this weapon. Duplicate prevented.");return;}
  for(ItemStack existing:p.getEnderChest().getContents())if(identity!=null&&identity.equals(plugin.getWeapons().identity(existing))){p.sendMessage("§cYou already have this weapon in your Ender Chest. Duplicate prevented.");return;}
  if(identity!=null&&identity.equals(plugin.getWeapons().identity(p.getInventory().getItemInOffHand()))){p.sendMessage("§cYou already have this weapon in your offhand. Duplicate prevented.");return;}
  var overflow=p.getInventory().addItem(item);for(ItemStack stack:overflow.values())p.getWorld().dropItemNaturally(p.getLocation(),stack);p.sendMessage("§aLegendary weapon delivered.");
 }
}
