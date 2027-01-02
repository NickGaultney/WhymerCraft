package com.whymertech.worldresetondeath.guides;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import com.whymertech.worldresetondeath.Ambushes;
import com.whymertech.worldresetondeath.Augments;
import com.whymertech.worldresetondeath.DifficultyScaler;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;
import com.whymertech.worldresetondeath.Stages;
import com.whymertech.worldresetondeath.listeners.DeathListener;
import com.whymertech.worldresetondeath.trials.PracticeTrial;
import com.whymertech.worldresetondeath.trials.Relic;
import com.whymertech.worldresetondeath.trials.Trial;
import com.whymertech.worldresetondeath.trials.Trials;

/** What the guides say. Settings and numbers come from the game itself, so that the answers stay right. */
final class GuideTexts {

    /**
     * Something to ask a guide.
     *
     * @param command what it does instead of giving an answer, or null
     */
    record Topic(String question, Supplier<Component> answer, String command) {}

    private static final String NO_WORLD = "There's no world right now. Ask me again when there is one.";

    private final GameManager gameManager;
    private final Trials trials;
    private final Augments augments;
    private final DifficultyScaler scaler;
    private final Ambushes ambushes;

    GuideTexts(GameManager gameManager, Trials trials, Augments augments, DifficultyScaler scaler, Ambushes ambushes) {
        this.gameManager = gameManager;
        this.trials = trials;
        this.augments = augments;
        this.scaler = scaler;
        this.ambushes = ambushes;
    }

    private static Topic topic(String question, Supplier<String> answer) {
        return new Topic(question, () -> Component.text(answer.get()), null);
    }

    /** For what only makes sense while there's a run. */
    private Topic live(String question, Supplier<Component> answer) {
        return new Topic(question, () -> gameManager.isWorldReady() ? answer.get() : Component.text(NO_WORLD), null);
    }

    private static Topic command(String question, String command) {
        return new Topic(question, null, command);
    }

    List<Topic> topics(Guide guide) {
        return switch (guide) {
            case GUIDE -> List.of(
                topic("What is this?", () -> "We go into a world together to find a special item, the objective, and put it in an ender chest. If too many of us die, we lose our items and start again in the same world."),
                command("Show me how it works", "training first"),
                live("What do we need now?", this::objective),
                topic("What do I do first?", () -> "Pick a role with the eye of ender in your hotbar. Then type /join to go into the world. Stay close to the others for the first night."),
                topic("What if I die?", this::death),
                topic("What do we keep?", () -> "Everything we've built, the relics we've won, and the roles you've unlocked. Items and experience are gone when a run ends. What we've mined grows back."));
            case COACH -> List.of(
                topic("What's a role?", () -> "It decides what you start with, what you're good at, and what you're bad at. You keep it until the run ends, so choose well."),
                topic("Which one is good to start with?", () -> "The Adventurer can do a bit of everything. The Archer is good if you'd rather keep your distance, and the Farmer if you'd rather stay home and feed everyone."),
                topic("How do I get more roles?", () -> gameManager.areUnlocksEnabled()
                    ? "Each locked role has something to do for it during runs. After that, use /challenge in a run to fight for it. Win, and it's yours for good."
                    : "You don't have to. Everyone can pick any role right now."),
                topic("Which ones go well together?", () -> "A Miner finds what a Blacksmith needs. A Farmer grows what a Glutton eats. A Blood Medic looks after a Barbarian, who is strongest when they're hurt. Potions from a Mad Scientist help anyone. But a Scout and The Hat are too much of the same: both are mostly good at getting around."),
                command("Can I try one first?", "training"),
                command("Show me the roles", "role"),
                command("What do I have to do for each?", "unlocks"));
            case UNDERTAKER -> List.of(
                topic("What happens when I die?", this::death),
                topic("How do I bring someone back?", this::revival),
                topic("How much time is there?", () -> "After " + DeathListener.SECONDS_UNTIL_HUNTED / 60 + " minutes, every monster near the zombie attacks it. Until then it's safe from most things, even from daylight. Just don't hit it yourself!"),
                topic("Is there a price?", () -> "Yes. Each time someone dies and leaves a zombie, monsters get " + percent(GameManager.MULTIPLIER_PER_DEATH) + " more health and damage for the rest of the run. Losing a trial counts as one death too."),
                live("Who's dead right now?", this::dead),
                command("Can I practice that?", "training graveyard"));
            case CHALLENGER -> List.of(
                topic("What are trials?", () -> "Places with a fight or a challenge, up to " + Trials.FARTHEST + " blocks from spawn. Win one and everyone gets its relic, a special item for every run in that world. Nobody really dies in there. But losing one counts as a death, so bring armor and weapons!"),
                topic("How do we start one?", () -> "Click the lectern at spawn, or use /trials, to vote. Then follow the compass to the one we've chosen. Win or lose, we can choose another one the next morning."),
                live("Which ones can we choose now?", this::choices),
                topic("Can I practice?", () -> names(PracticeTrial.forEveryone()) + ", with nothing to lose. The others have to be faced for real!"),
                command("Practice a trial", "training trials"),
                topic("What are role fights?", () -> gameManager.areUnlocksEnabled()
                    ? "Once you've done what a role asks for, /challenge makes an arena appear near you. Win there and you've unlocked the role. Lose, and you can try again."
                    : "Fights to unlock roles. We don't need them right now, because every role is open to everyone."));
            case COLLECTOR -> List.of(
                topic("What are relics?", () -> "Special items that we win in trials. They belong to the world we won them in, and work in every run there. A new world starts without any."),
                topic("Who gets them?", () -> "Everyone! Each player has their own copy, even if they weren't there when it was won."),
                topic("Where are mine?", this::vault),
                topic("What's the charm pouch?", () -> "Small relics, called charms, go in there so they don't fill your inventory. Right-click the pouch or use /pouch to open it. Take out the ones you want to use, the others work from inside."),
                live("Which ones do we have?", this::relics),
                command("Can I try them out?", "training relics"));
            case WATCHMAN -> List.of(
                topic("Does it get harder?", this::scaling),
                topic("What's an ambush?", this::ambush),
                command("Show me an ambush", "training street"),
                topic("How do I stay safe?", () -> "Put torches around you. Hold one in your hand to see where monsters can come from: red spots are always dark, and yellow ones only at night. Use /light to change that."),
                topic("What are augments?", () -> gameManager.getAugmentsPerDay() == 0
                    ? "A twist that changes the rules for a day. They're turned off right now."
                    : "A twist that changes the rules for a day, with " + (gameManager.getAugmentsPerDay() == 1 ? "a new one" : gameManager.getAugmentsPerDay() + " new ones") + " every morning. Some help us, and some help the monsters."),
                topic("What are curses?", () -> gameManager.areStagesEnabled()
                    ? "Every objective we clear gives everyone 2 extra hearts, and a curse that lasts for the rest of the run. We vote on which one, with /curse."
                    : "They come after an objective in runs with more than one. Runs have only one right now, so there aren't any."),
                live("What's going on today?", this::today));
            case SLAYER -> List.of(
                topic("What about the dragon?", () -> gameManager.hasHardBosses()
                    ? "Each crystal gives it a power, and breaking one makes the rest stronger. So choose the order well! At half its health it comes for your home base. Go back and defend it! At a quarter it flees to The End, and the island falls apart."
                    : "It's the one you know: break the crystals, and then hit it."),
                topic("And the Wither?", () -> gameManager.hasHardBosses()
                    ? "It takes everyone to its arena and splits into three: a thief of potion effects, one that raises skeletons from graves, and one that shoots fast. When one dies, its ghost takes over someone's body. Splash Weakness on them, or beat them, to set them free."
                    : "It's the one you know: soul sand, three skulls, and run."),
                topic("How do I get ready?", () -> gameManager.hasHardBosses()
                    ? "Enchanted diamond armor, a good bow, and plenty of food for everyone. Bring blocks for the dragon, and splash Weakness for the Wither. And let everyone come along: both are made for a team."
                    : "Good armor, a bow and plenty of food for everyone."),
                topic("When do we have to fight them?", () -> "When what we need comes from one of them, or when you feel like it. Ask The Guide what we need now."));
        };
    }

    private static String percent(double part) {
        return Math.round(part * 100) + "%";
    }

    private Component objective() {
        Component item = Component.translatable(gameManager.getObjectiveMaterial().translationKey(), NamedTextColor.GOLD);
        if (!gameManager.isStaged()) return Component.text("We need this: ").append(item).append(Component.text(". Put it in an ender chest and we win!"));
        int cleared = gameManager.getClearedObjectives().size();
        String after = cleared >= Stages.STAGES_TO_WIN ? "We've already won this run. Now we're seeing how far we get!"
            : "We've cleared " + cleared + " of the " + Stages.STAGES_TO_WIN + " that it takes to win.";
        return Component.text("We need this: ").append(item).append(Component.text(". Put it in an ender chest. " + after));
    }

    private String death() {
        String text = gameManager.isReviveEnabled()
            ? "you become a ghost, and a zombie with your name appears at spawn. Your friends can bring you back with it. If it dies, or someone else does before you're back, the run is over."
            : "there are no revives in this run. Once someone is really dead, it's over for all of us.";
        if (gameManager.isWorldReady() && gameManager.isActive(Handicap.RESPAWN)) {
            return Handicap.RESPAWN.description(gameManager.getHandicapNights(Handicap.RESPAWN)) + " After that, " + text;
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private String revival() {
        if (!gameManager.isReviveEnabled()) return "You can't. Reviving is turned off in this run.";
        String potion = "Throw a splash potion of weakness at the zombie with their name.";
        if (!gameManager.isWorldReady() || gameManager.getHomeBase() == null) return potion + " You brew one from a fermented spider eye, a bottle of water and gunpowder.";
        return potion + " The home base has a machine that does it by itself, as long as there are potions in its dispenser. The first ones are in the ender chest there.";
    }

    private Component dead() {
        List<String> names = gameManager.getDeadPlayerNames();
        if (names.isEmpty()) return Component.text("Nobody! Let's keep it that way.");
        return Component.text(String.join(" and ", names), NamedTextColor.RED).append(Component.text(names.size() == 1 ? " is. Someone should help them, quickly!" : " are. Someone should help them, quickly!", NamedTextColor.WHITE));
    }

    private Component choices() {
        Trial chosen = trials.chosen();
        if (chosen != null) return Component.text("We've chosen " + chosen.title() + ". Win it, and everyone gets the ").append(name(chosen.prize())).append(Component.text("."));
        List<Trial> choices = trials.choices();
        if (choices.isEmpty()) return Component.text("None right now. New ones come once someone is in the world, or in the morning after giving up on one.");
        Component text = Component.text("These, each with its prize:");
        for (Trial trial : choices) text = text.appendNewline().append(Component.text("- " + trial.title() + ": ")).append(name(trial.prize()));
        return text;
    }

    /** Such as "A, B or C". */
    private static String names(List<Trial> trials) {
        String all = trials.stream().map(Trial::title).collect(Collectors.joining(", "));
        int last = all.lastIndexOf(", ");
        return last < 0 ? all : all.substring(0, last) + " or " + all.substring(last + 2);
    }

    private static Component name(Relic relic) {
        return Component.text(relic.title(), NamedTextColor.AQUA);
    }

    private String vault() {
        int limit = gameManager.getRelicLimit();
        return "In the vault at spawn. Right-click it at the start of a run to take yours. "
            + (limit == 0 ? "You can bring all of them." : "You can bring " + limit + " in each run, so choose well.");
    }

    private Component relics() {
        List<Relic> relics = trials.relics().won();
        if (relics.isEmpty()) return Component.text("None in this world yet. Talk to The Challenger about that!");
        return Component.text("In this world: ").append(Component.text(relics.stream().map(Relic::title).collect(Collectors.joining(", ")), NamedTextColor.AQUA));
    }

    private String scaling() {
        if (!gameManager.isScalingEnabled()) return "Not with time, because that's turned off. Only when someone dies.";
        return "Yes. Every " + DifficultyScaler.NIGHTS_PER_LEVEL + " nights, more monsters come and they get faster. "
            + (gameManager.isWorldReady() && gameManager.isActive(Handicap.CALM) ? gameManager.describe(Handicap.CALM) : "So don't take longer than you need.");
    }

    private String ambush() {
        if (!gameManager.isScalingEnabled()) return "Monsters that come out of the dark just for you. They're turned off right now.";
        return "Every " + Ambushes.MIN_SECONDS / 60 + " to " + Ambushes.MAX_SECONDS / 60 + " minutes, something comes at you out of the dark. You hear a cave sound "
            + Ambushes.WARNING_SECONDS + " seconds before. If there's light everywhere around you, nothing comes.";
    }

    private Component today() {
        int nights = gameManager.nightsPassed();
        Component text = Component.text((nights == 0 ? "It's the first day" : nights == 1 ? "One night has passed" : nights + " nights have passed") + ". " + scaler.describe() + " "
            + (ambushes.size() == 0 ? "There are no ambushes yet." : "Ambushes are " + (ambushes.size() == 1 ? "one monster" : ambushes.size() + " monsters") + " at a time."));
        if (!augments.getCurrent().isEmpty()) text = text.appendNewline().append(Component.text("Today: " + augments.getCurrent().stream().map(augment -> augment.title()).collect(Collectors.joining(", ")), NamedTextColor.GOLD));
        if (!gameManager.getCurses().isEmpty()) text = text.appendNewline().append(Component.text("Curses: " + gameManager.getCurses().stream().map(curse -> curse.title()).collect(Collectors.joining(", ")), NamedTextColor.RED));
        return text;
    }
}
