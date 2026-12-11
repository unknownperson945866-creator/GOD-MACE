package com.alex.godspearmace;

import com.alex.godspearmace.ability.mace.MaceAbilities;
import com.alex.godspearmace.ability.spear.SpearAbilities;
import com.alex.godspearmace.command.GodItemCommand;
import com.alex.godspearmace.gui.WeaponGui;
import com.alex.godspearmace.item.WeaponItems;
import com.alex.godspearmace.listener.WeaponListener;
import com.alex.godspearmace.particle.AuraManager;
import com.alex.godspearmace.protection.TargetProtection;
import com.alex.godspearmace.resourcepack.PackServer;
import com.alex.godspearmace.util.Cooldowns;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.file.FileConfiguration;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class GodSpearMacePlugin extends JavaPlugin {
 private WeaponItems weapons; private TargetProtection protection; private Cooldowns cooldowns; private AuraManager auraManager; private MaceAbilities maceAbilities; private SpearAbilities spearAbilities; private WeaponGui gui; private PackServer packServer; private FileConfiguration maceConfig,spearConfig;
 @Override public void onEnable(){saveDefaultConfig();for(String f:new String[]{"messages.yml","mace.yml","spear.yml","gui.yml"})saveResource(f,false);loadAbilityConfigs();weapons=new WeaponItems(this);protection=new TargetProtection(this);cooldowns=new Cooldowns();auraManager=new AuraManager(this);maceAbilities=new MaceAbilities(this);spearAbilities=new SpearAbilities(this);gui=new WeaponGui(this);packServer=new PackServer(this);
  Bukkit.getPluginManager().registerEvents(new WeaponListener(this),this);Bukkit.getPluginManager().registerEvents(gui,this);GodItemCommand cmd=new GodItemCommand(this);getCommand("goditem").setExecutor(cmd);getCommand("goditem").setTabCompleter(cmd);
  getServer().getScheduler().runTask(this,()->{
   Bukkit.getOnlinePlayers().forEach(weapons::migratePlayerInventory);
   for(World world:Bukkit.getWorlds())for(Chunk chunk:world.getLoadedChunks())weapons.migrateLoadedChunk(chunk);
  });
  if(getConfig().getBoolean("resource-pack.enabled",true)){copyPackResources();try{packServer.generate();}catch(Exception ex){getLogger().warning("Resource pack generation: "+ex.getMessage());}}
  getServer().getScheduler().runTaskTimer(this,()->{for(var p:Bukkit.getOnlinePlayers())maceAbilities.checkAngelAura(p);},20L,5L);
  getServer().getScheduler().runTaskTimer(this,()->{for(var p:Bukkit.getOnlinePlayers()){
   boolean mace=weapons.isMace(p.getInventory().getItemInMainHand())||weapons.isMace(p.getInventory().getItemInOffHand());
   boolean spear=weapons.isSpear(p.getInventory().getItemInMainHand())||weapons.isSpear(p.getInventory().getItemInOffHand());
   if(!mace)maceAbilities.releaseIfNotHeld(p);
   if(!spear)spearAbilities.releaseIfNotHeld(p);
   if(!p.isDead()&&(mace||spear)){if(getConfig().getBoolean("general.saturation",true)){p.setFoodLevel(20);p.setSaturation(20);}auraManager.start(p);}else auraManager.stop(p.getUniqueId());
  }},20L,20L);
  getLogger().info("GOD SPEAR MACE enabled. Native Paper 1.21.11 NETHERITE_SPEAR material is in use.");
 }
 public void loadAbilityConfigs(){maceConfig=YamlConfiguration.loadConfiguration(new File(getDataFolder(),"mace.yml"));spearConfig=YamlConfiguration.loadConfiguration(new File(getDataFolder(),"spear.yml"));}
 public boolean maceEnabled(String key){return maceConfig==null||maceConfig.getBoolean("abilities."+key,true);}
 public boolean spearEnabled(String key){return spearConfig==null||spearConfig.getBoolean("abilities."+key,true);}
 public void copyPackResources(){
  Path folder=getDataFolder().toPath().resolve("resources-pack");
  try(InputStream stream=getResource("resources-pack.zip")){
   if(stream==null){getLogger().warning("Embedded resources-pack.zip is missing.");return;}
   Files.createDirectories(folder);
   if(Files.exists(folder)){try(var paths=Files.walk(folder)){for(Path old:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(old);}}
   Files.createDirectories(folder);
   try(ZipInputStream zip=new ZipInputStream(stream)){
    ZipEntry entry;
    while((entry=zip.getNextEntry())!=null){
     Path output=folder.resolve(entry.getName()).normalize();
     if(!output.startsWith(folder))throw new IllegalStateException("Invalid resource pack entry: "+entry.getName());
     if(entry.isDirectory())Files.createDirectories(output);
     else {Files.createDirectories(output.getParent());Files.copy(zip,output,java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
     zip.closeEntry();
    }
   }
  }catch(Exception ex){getLogger().warning("Could not extract embedded resource pack: "+ex.getMessage());}
 }
 @Override public void onDisable(){if(spearAbilities!=null){spearAbilities.save();spearAbilities.cleanup();}if(auraManager!=null)auraManager.stopAll();if(maceAbilities!=null)maceAbilities.cleanup();if(packServer!=null)packServer.close();}
 public WeaponItems getWeapons(){return weapons;} public TargetProtection getProtection(){return protection;} public Cooldowns getCooldowns(){return cooldowns;} public AuraManager getAuraManager(){return auraManager;} public MaceAbilities getMaceAbilities(){return maceAbilities;} public SpearAbilities getSpearAbilities(){return spearAbilities;} public WeaponGui getGui(){return gui;} public PackServer getPackServer(){return packServer;}
}
