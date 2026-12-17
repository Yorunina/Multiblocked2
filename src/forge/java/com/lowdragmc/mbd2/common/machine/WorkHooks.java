package com.lowdragmc.mbd2.common.machine;

import com.lowdragmc.mbd2.MBD2;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;

public final class WorkHooks {
    @FunctionalInterface public interface Callback { boolean run(MachineWork work); }
    private static volatile WorkHooks current = new WorkHooks();
    private final Map<ResourceLocation, Map<String, Callback>> handlers = new HashMap<>();

    public static WorkHooks reload() {
        current = new WorkHooks();
        return current;
    }

    public void on(String recipe, String phase, Callback callback) {
        switch (phase) {
            case "check", "start", "tick", "finish" -> handlers.computeIfAbsent(ResourceLocation.parse(recipe), key -> new HashMap<>()).put(phase, callback);
            default -> throw new IllegalArgumentException("Invalid phase " + phase);
        }
    }

    static boolean has(ResourceLocation id, String phase) {
        var hooks = current.handlers.get(id);
        return hooks != null && hooks.containsKey(phase);
    }

    static boolean run(ResourceLocation id, String phase, MachineWork work) {
        var hooks = current.handlers.get(id);
        if (hooks == null) return false;
        var fn = hooks.get(phase);
        if (fn == null) return true;
        try {
            return fn.run(work);
        } catch (RuntimeException error) {
            current.handlers.remove(id);
            MBD2.LOGGER.error("Disabled {} callback {} until script reload", id, phase, error);
            return false;
        }
    }
}
