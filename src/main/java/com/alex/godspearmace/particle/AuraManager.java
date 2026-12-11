package com.alex.godspearmace.particle;
import com.alex.godspearmace.*;
import org.bukkit.*; import org.bukkit.entity.Player; import org.bukkit.scheduler.BukkitTask; import java.util.*;
public final class AuraManager {
 private final GodSpearMacePlugin plugin; private final Map<UUID,BukkitTask> tasks=new HashMap<>();
 public AuraManager(GodSpearMacePlugin p){plugin=p;}
 public void start(Player p){ if(tasks.containsKey(p.getUniqueId())) return; BukkitTask t=plugin.getServer().getScheduler().runTaskTimer(plugin,()->{
  if(!p.isOnline()||p.isDead()){stop(p.getUniqueId());return;} var main=plugin.getWeapons();
  boolean mace=main.isMace(p.getInventory().getItemInMainHand())||main.isMace(p.getInventory().getItemInOffHand());
  boolean spear=main.isSpear(p.getInventory().getItemInMainHand())||main.isSpear(p.getInventory().getItemInOffHand());
  if(!mace&&!spear){stop(p.getUniqueId());return;} Location l=p.getLocation().add(0,1,0);
  if(mace)p.getWorld().spawnParticle(Particle.SOUL,l,3,.35,.55,.35,.01);
  if(spear)p.getWorld().spawnParticle(Particle.LAVA,l,1,.35,.55,.35,0);
  if(mace&&spear)p.getWorld().spawnParticle(Particle.FLAME,l,2,.3,.5,.3,.005);
 },1L,Math.max(2,plugin.getConfig().getLong("general.aura-period-ticks",10))); tasks.put(p.getUniqueId(),t); }
 public void stop(UUID id){BukkitTask t=tasks.remove(id);if(t!=null)t.cancel();} public void stopAll(){tasks.values().forEach(BukkitTask::cancel);tasks.clear();}
}
