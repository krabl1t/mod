package dev.smartmending;

import dev.smartmending.core.Settings;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.function.Supplier;

class ConfigScreen extends Screen {
    private final Settings c;
    private int row;

    ConfigScreen(Settings c) { super(Text.literal("Smart Mending")); this.c = c; }

    @Override protected void init() {
        row = 0;
        option(() -> "Enabled: " + c.enabled, () -> c.enabled = !c.enabled);
        option(() -> "Auto-activate on XP bottles: " + c.autoActivate, () -> c.autoActivate = !c.autoActivate);
        option(() -> "Armor swapping: " + c.manageArmor, () -> c.manageArmor = !c.manageArmor);
        option(() -> "Priority: " + c.priority, () -> c.priority =
                Settings.Priority.values()[(c.priority.ordinal() + 1) % 3]);
        option(() -> "Max pieces off at once: " + c.maxRemoved, () -> c.maxRemoved = c.maxRemoved % 3 + 1);
        option(() -> "Confirm delay (ticks): " + c.confirmTicks, () -> c.confirmTicks = c.confirmTicks % 40 + 5);
        option(() -> "Notifications: " + c.notifications, () -> c.notifications = !c.notifications);
        option(() -> "Status line: " + c.hud, () -> c.hud = !c.hud);
        option(() -> "Debug: " + c.debug, () -> c.debug = !c.debug);
    }

    private void option(Supplier<String> label, Runnable change) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label.get()), button -> {
            change.run();
            button.setMessage(Text.literal(label.get()));
        }).dimensions(width / 2 - 110, 30 + 22 * row++, 220, 20).build());
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 14, 0xFFFFFFFF);
    }

    @Override public void close() {
        SmartMendingClient.save();
        super.close();
    }
}
