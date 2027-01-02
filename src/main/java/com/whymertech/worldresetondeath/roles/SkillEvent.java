package com.whymertech.worldresetondeath.roles;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Happens when a player has done something that only their role can do, so that the training ground can teach it. */
public class SkillEvent extends PlayerEvent {

    public enum Skill {
        SWITCH_SHOT, DRAIN_LIFE, HEAL_TEAMMATE, HEAL_WITHOUT_ARMOR, SWITCH_SHAPE, BUILD_SHAPE, BUILD_BLUEPRINT, HEAL_IN_WATER, NEW_OFFERS, HARVEST, PLACE_SCARECROW,
        FISH_WITH_BAIT, YANK, HIT_ON_HOOK, FIND_FAVORITE, EAT_FAVORITE, EAT_MEAL, EAT_ORE, STACK_BUFF, FLY_THROUGH_WALLS, HIDE, BACKSTAB, DOUBLE_JUMP, DIG_BIG, CATCH, LET_OUT
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final Skill skill;

    private SkillEvent(Player player, Skill skill) {
        super(player);
        this.skill = skill;
    }

    public static void call(Player player, Skill skill) {
        new SkillEvent(player, skill).callEvent();
    }

    public Skill getSkill() {
        return skill;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
