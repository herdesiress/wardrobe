package island.wardrobe;

import java.net.URI;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

final class CreditsScreen extends Screen {
    private final Screen parent;
    private int top;
    private int panelWidth;

    CreditsScreen(Screen parent) {
        super(Component.literal("Credits"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        top = Math.max(6, (height - 140) / 2);
        panelWidth = Math.min(250, width - 16);
        int left = (width - panelWidth) / 2;
        addRenderableWidget(Button.builder(Component.literal("Copy Discord handle"), button -> {
            minecraft.keyboardHandler.setClipboard("herdesire.s");
            button.setMessage(Component.literal("Copied herdesire.s"));
        }).bounds(left + 8, top + 41, panelWidth - 16, 18).build());
        link("Trident", "https://github.com/pe3ep/Trident", left + 8, top + 66);
        link("Compact Fishing Messages", "https://modrinth.com/mod/mcci-compact-fishing-message", left + 8, top + 90);
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(width / 2 - 32, top + 114, 64, 18).build());
    }

    private void link(String title, String url, int x, int y) {
        addRenderableWidget(Button.builder(Component.literal(title),
                ignored -> Util.getPlatform().openUri(URI.create(url)))
                .bounds(x, y, panelWidth - 16, 18).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x9C000000);
        int left = (width - panelWidth) / 2;
        graphics.fill(left, top, left + panelWidth, top + 140, 0xE1181818);
        graphics.drawCenteredString(font, title, width / 2, top + 9, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Made by @herdesire.s on Discord", width / 2, top + 26, 0xFFE0E0E0);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
