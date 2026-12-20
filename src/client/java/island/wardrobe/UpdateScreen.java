package island.wardrobe;

import java.net.URI;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

final class UpdateScreen extends Screen {
    private final Screen parent;
    private final boolean prompt;
    private Button update;
    private Button check;
    private Button mute;
    private Button relaunch;
    private int x;
    private int y;
    private int span;
    private boolean relaunchSupported;

    UpdateScreen(Screen parent, boolean prompt) {
        super(Component.literal(prompt ? "Wardrobe update available" : "Wardrobe updates"));
        this.parent = parent;
        this.prompt = prompt;
    }

    @Override
    protected void init() {
        relaunchSupported = WardrobeUpdates.canRelaunch();
        span = Math.min(318, width - 20);
        x = (width - span) / 2;
        y = Math.max(8, (height - 169) / 2);
        int half = span / 2;
        update = addRenderableWidget(Button.builder(installLabel(),
                ignored -> WardrobeUpdates.install(minecraft)).bounds(x + 8, y + 67, half - 10, 20).build());
        check = addRenderableWidget(Button.builder(Component.literal("Check now"),
                ignored -> WardrobeUpdates.check(minecraft, false)).bounds(x + half + 2, y + 67, half - 10, 20).build());
        mute = addRenderableWidget(Button.builder(muteLabel(), ignored -> {
            Wardrobe.preferences.muteUpdates = !Wardrobe.preferences.muteUpdates;
            Wardrobe.save();
            mute.setMessage(muteLabel());
        }).bounds(x + 8, y + 91, half - 10, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Open GitHub releases"),
                ignored -> Util.getPlatform().openUri(URI.create(WardrobeUpdates.PAGE)))
                .bounds(x + half + 2, y + 91, half - 10, 20).build());
        relaunch = addRenderableWidget(Button.builder(relaunchLabel(), button -> {
            Wardrobe.preferences.relaunchAfterUpdate = !Wardrobe.preferences.relaunchAfterUpdate;
            Wardrobe.save();
            button.setMessage(relaunchLabel());
            update.setMessage(installLabel());
        }).bounds(x + 8, y + 115, span - 16, 20).build());
        relaunch.setTooltip(Tooltip.create(Component.literal(relaunchSupported
                ? "Quit Minecraft and relaunch through OneClient after the new JAR is verified."
                : "Automatic relaunch requires OneClient on macOS.")));
        addRenderableWidget(Button.builder(Component.literal(prompt ? "Ignore until next login" : "Done"), ignored -> onClose())
                .bounds(x + 8, y + 139, span - 16, 20).build());
        tick();
    }

    private Component installLabel() {
        return Component.literal(relaunchSupported && Wardrobe.preferences.relaunchAfterUpdate
                ? "Install and relaunch" : "Install for next launch");
    }

    private Component relaunchLabel() {
        return Component.literal(!relaunchSupported ? "Auto-relaunch unavailable"
                : Wardrobe.preferences.relaunchAfterUpdate ? "Relaunch after update on" : "Relaunch after update off");
    }

    private Component muteLabel() {
        return Component.literal(Wardrobe.preferences.muteUpdates ? "Unmute prompts" : "Mute prompts");
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xA6000000);
        graphics.fill(x, y, x + span, y + 166, 0xEE202A35);
        graphics.drawCenteredString(font, title, width / 2, y + 10, 0xFFFFFFFF);
        var status = font.split(Component.literal(WardrobeUpdates.status()), span - 16);
        for (int i = 0; i < Math.min(2, status.size()); i++) {
            graphics.drawCenteredString(font, status.get(i), width / 2, y + 25 + i * 10, 0xFFFFFFFF);
        }
        graphics.drawCenteredString(font, "Check or install later in Island Tools → Updates.",
                width / 2, y + 52, 0xFFDBDFE4);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void tick() {
        update.active = WardrobeUpdates.canInstall();
        check.active = WardrobeUpdates.canCheck();
        relaunch.active = relaunchSupported && WardrobeUpdates.relaunchSettingEditable();
    }

    @Override
    public void onClose() {
        if (prompt) WardrobeUpdates.ignore();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
