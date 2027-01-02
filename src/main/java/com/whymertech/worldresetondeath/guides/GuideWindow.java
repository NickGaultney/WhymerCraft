package com.whymertech.worldresetondeath.guides;

import java.time.Duration;
import java.util.List;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/** The window in which a guide talks. Every answer comes with the same questions below it. */
final class GuideWindow {

    private static final int TEXT_WIDTH = 300;
    private static final int BUTTON_WIDTH = 200;
    private static final ClickCallback.Options CLICKS = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofHours(1)).build();

    private final GuideTexts texts;

    GuideWindow(GuideTexts texts) {
        this.texts = texts;
    }

    void open(Player player, Guide guide) {
        show(player, guide, Component.text(guide.greeting()), null);
    }

    /** @param asked the question this answers, or null */
    private void show(Player player, Guide guide, Component text, GuideTexts.Topic asked) {
        List<GuideTexts.Topic> topics = texts.topics(guide);
        List<ActionButton> buttons = topics.stream().map(topic -> createButton(player, guide, topic)).toList();
        Component body = asked == null ? text : Component.text(asked.question(), NamedTextColor.YELLOW).appendNewline().append(text.colorIfAbsent(NamedTextColor.WHITE));
        player.showDialog(Dialog.create(factory -> factory.empty()
            .base(DialogBase.builder(Component.text(guide.title(), NamedTextColor.GOLD))
                .body(List.of(DialogBody.plainMessage(body, TEXT_WIDTH)))
                .build())
            .type(DialogType.multiAction(buttons).columns(1).exitAction(ActionButton.builder(Component.text("Bye!")).width(BUTTON_WIDTH).build()).build())));
    }

    private ActionButton createButton(Player player, Guide guide, GuideTexts.Topic topic) {
        return ActionButton.builder(Component.text(topic.question()))
            .width(BUTTON_WIDTH)
            .action(DialogAction.customClick((response, audience) -> {
                if (topic.command() != null) player.performCommand(topic.command());
                else show(player, guide, topic.answer().get(), topic);
            }, CLICKS))
            .build();
    }
}
