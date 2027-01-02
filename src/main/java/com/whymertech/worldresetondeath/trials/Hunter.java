package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.entity.EntityType;

import com.whymertech.worldresetondeath.challenges.BossAbility;

/** A small boss with one trick. */
record Hunter(String name, EntityType type, double health, double damage, double speed, double size, BossAbility ability) {

    static final List<Hunter> ALL = List.of(
        new Hunter("Grix the Quick", EntityType.HUSK, 45, 4, 0.3, 1.1, BossAbility.LEAP),
        new Hunter("Old Rattle", EntityType.STRAY, 45, 4, 0.27, 1.2, BossAbility.VOLLEY),
        new Hunter("Mother Web", EntityType.SPIDER, 50, 4, 0.32, 1.5, BossAbility.WEBS),
        new Hunter("Skarn the Axe", EntityType.VINDICATOR, 55, 4, 0.32, 1.2, BossAbility.CHARGE),
        new Hunter("The Collector", EntityType.WITHER_SKELETON, 60, 5, 0.28, 1.3, BossAbility.SLAM));

    /** One for a place without walls. Webs only work in a room. */
    static Hunter pickForOutside() {
        List<Hunter> hunters = ALL.stream().filter(hunter -> hunter.ability() != BossAbility.WEBS).toList();
        return hunters.get(ThreadLocalRandom.current().nextInt(hunters.size()));
    }
}
