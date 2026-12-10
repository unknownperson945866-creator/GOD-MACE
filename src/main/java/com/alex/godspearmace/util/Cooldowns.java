package com.alex.godspearmace.util;
import java.util.*;
public final class Cooldowns {
    private final Map<UUID, Map<String, Long>> ends = new HashMap<>();
    public boolean ready(UUID id, String key) { return ends.getOrDefault(id, Map.of()).getOrDefault(key, 0L) <= System.currentTimeMillis(); }
    public void set(UUID id, String key, long seconds) { ends.computeIfAbsent(id, k -> new HashMap<>()).put(key, System.currentTimeMillis()+seconds*1000L); }
    public long remaining(UUID id, String key) { return Math.max(0, (ends.getOrDefault(id, Map.of()).getOrDefault(key,0L)-System.currentTimeMillis()+999)/1000); }
    public void clear(UUID id) { ends.remove(id); }
}
