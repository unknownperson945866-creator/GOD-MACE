package com.alex.godspearmace.command;
import com.alex.godspearmace.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class GodItemCommand implements CommandExecutor,TabCompleter {
    private final GodSpearMacePlugin plugin;
    public GodItemCommand(GodSpearMacePlugin plugin){this.plugin=plugin;}
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(args.length==0){if(!(sender instanceof Player player)){sender.sendMessage("Players only.");return true;}if(!sender.hasPermission("goditem.admin")){sender.sendMessage("§cNo permission.");return true;}plugin.getGui().open(player);return true;}
        if(!sender.hasPermission("goditem.admin")){sender.sendMessage("§cNo permission.");return true;}
        if(args[0].equalsIgnoreCase("give")){
            if(args.length!=3){sender.sendMessage("§eUsage: /goditem give <player> <mace|spear>");return true;}
            Player target=plugin.getServer().getPlayerExact(args[1]);if(target==null){sender.sendMessage("§cPlayer not found or offline.");return true;}
            ItemStack item=switch(args[2].toLowerCase(Locale.ROOT)){case "mace"->plugin.getWeapons().createMace();case "spear"->plugin.getWeapons().createSpear();default->null;};
            if(item==null){sender.sendMessage("§cChoose mace or spear.");return true;}
            String identity=plugin.getWeapons().identity(item);
            if(plugin.getSpearAbilities().hasEscrowedWeapon(target.getUniqueId(), identity)){sender.sendMessage("§cTarget already has this weapon temporarily in use.");return true;}
            for(ItemStack existing:target.getInventory().getContents())if(identity.equals(plugin.getWeapons().identity(existing))){sender.sendMessage("§cTarget already has this weapon; duplicate prevented.");return true;}
            for(ItemStack existing:target.getEnderChest().getContents())if(identity.equals(plugin.getWeapons().identity(existing))){sender.sendMessage("§cTarget already has this weapon in their Ender Chest; duplicate prevented.");return true;}
            if(identity.equals(plugin.getWeapons().identity(target.getInventory().getItemInOffHand()))){sender.sendMessage("§cTarget already has this weapon in their offhand; duplicate prevented.");return true;}
            Map<Integer,ItemStack> overflow=target.getInventory().addItem(item);for(ItemStack stack:overflow.values())target.getWorld().dropItemNaturally(target.getLocation(),stack);
            target.sendMessage("§6You received a legendary weapon: "+item.getItemMeta().getDisplayName());sender.sendMessage("§aGave "+args[2].toLowerCase(Locale.ROOT)+" to "+target.getName()+".");return true;
        }
        if(args[0].equalsIgnoreCase("pack")&&args.length>=2){switch(args[1].toLowerCase(Locale.ROOT)){
            case "reload"->{plugin.reloadConfig();plugin.loadAbilityConfigs();try{plugin.copyPackResources();plugin.getPackServer().generate();sender.sendMessage("§aConfiguration and resource pack reloaded.");}catch(Exception ex){sender.sendMessage("§cReload failed: "+ex.getMessage());}}
            case "status"->sender.sendMessage(plugin.getPackServer().status());
            case "generate"->{try{plugin.copyPackResources();plugin.getPackServer().generate();sender.sendMessage("§aResource pack generated.");}catch(Exception ex){sender.sendMessage("§cPack generation failed: "+ex.getMessage());}}
            default->sender.sendMessage("§e/goditem pack <reload|status|generate>");}return true;}
        sender.sendMessage("§e/goditem | /goditem give <player> <mace|spear> | /goditem pack <reload|status|generate>");return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){
        if(args.length==1)return List.of("give","pack");
        if(args.length==2&&args[0].equalsIgnoreCase("give"))return plugin.getServer().getOnlinePlayers().stream().map(Player::getName).filter(n->n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        if(args.length==3&&args[0].equalsIgnoreCase("give"))return List.of("mace","spear");
        if(args.length==2&&args[0].equalsIgnoreCase("pack"))return List.of("reload","status","generate");return List.of();
    }
}
