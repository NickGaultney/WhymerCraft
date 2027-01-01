package com.whymertech.worldresetondeath;

import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Warden;
import org.bukkit.entity.memory.MemoryKey;

/** Changes who mobs are after. */
public final class MobTargets {

    private static boolean warned = false;

    private MobTargets() {}

    public static void forget(Mob mob) {
        LivingEntity target = mob.getTarget();
        mob.setTarget(null);
        mob.setMemory(MemoryKey.ANGRY_AT, null);
        if (mob instanceof Warden warden && target != null) warden.clearAnger(target);
        if (mob.getTarget() != null) eraseAttackTarget(mob);
    }

    /** Piglins and a few others only accept targets they picked themselves. Those just keep the one they have. */
    public static void attack(Mob mob, LivingEntity target) {
        if (!target.equals(mob.getTarget())) mob.setTarget(target);
    }

    /** Piglins, hoglins and some others keep their target in their memory, and Paper has no way to change that one. */
    private static void eraseAttackTarget(Mob mob) {
        try {
            Object handle = mob.getClass().getMethod("getHandle").invoke(mob);
            Object brain = handle.getClass().getMethod("getBrain").invoke(handle);
            Class<?> memoryType = Class.forName("net.minecraft.world.entity.ai.memory.MemoryModuleType");
            brain.getClass().getMethod("eraseMemory", memoryType).invoke(brain, memoryType.getField("ATTACK_TARGET").get(null));
        } catch (ReflectiveOperationException e) {
            // Minecraft changed how this works. These mobs just keep their own target then
            if (!warned) Bukkit.getLogger().warning("Piglins can't forget their target on this version of Minecraft: " + e);
            warned = true;
        }
    }
}
