package com.whymertech.worldresetondeath.roles;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Happens when a player switches between the run and practice, or between roles in practice. Whatever their role or their
 * relics are doing has to stop, and can't be waiting for anything anymore.
 */
public class AbilitiesResetEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    public AbilitiesResetEvent(Player player) {
        super(player);
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
