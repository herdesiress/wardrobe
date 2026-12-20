package island.wardrobe;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

final class SharingScreen extends Screen {
    private final Screen parent;
    private EditBox endpoint;
    private EditBox token;
    private Button toggle;
    private boolean advanced;

    SharingScreen(Screen parent) {
        super(Component.literal("Shared looks"));
        this.parent = parent;
        advanced = Wardrobe.preferences.relayUrl.isBlank() || Wardrobe.preferences.relayToken.isBlank();
    }

    @Override
    protected void init() {
        clearWidgets();
        int w = Math.min(290, width - 20);
        int x = (width - w) / 2;
        endpoint = new EditBox(font, x, 64, w, 19, Component.literal("Relay address"));
        endpoint.setMaxLength(300);
        endpoint.setValue(Wardrobe.preferences.relayUrl);
        endpoint.setHint(Component.literal("https://your-relay.example/v1/looks"));
        if (advanced) addRenderableWidget(endpoint);
        token = new EditBox(font, x, 90, w, 19, Component.literal("Relay access key"));
        token.setMaxLength(128);
        token.addFormatter((text, offset) -> FormattedCharSequence.forward("•".repeat(text.length()), Style.EMPTY));
        token.setHint(Component.literal(Wardrobe.preferences.relayToken.isEmpty() ? "Relay access key" : "Replace saved access key"));
        if (advanced) addRenderableWidget(token);
        toggle = addRenderableWidget(Button.builder(toggleLabel(), ignored -> {
            if (!Wardrobe.preferences.shareLooks && !ready()) {
                advanced = true;
                saveSettings();
                init();
                return;
            }
            var prefs = Wardrobe.preferences;
            prefs.shareLooks = !prefs.shareLooks;
            saveSettings();
            toggle.setMessage(toggleLabel());
        }).bounds(x, advanced ? 120 : 67, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal(advanced ? "Hide relay settings" : "Relay settings"), ignored -> {
            saveSettings();
            advanced = !advanced;
            init();
        }).bounds(x + w / 2 + 2, advanced ? 120 : 67, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(x + w - 50, advanced ? 163 : 112, 50, 20).build());
    }

    private boolean ready() {
        return SharedLooks.validEndpoint(endpoint.getValue().strip())
                && (token.getValue().strip().matches("[A-Za-z0-9._~-]{16,128}")
                    || Wardrobe.preferences.relayToken.matches("[A-Za-z0-9._~-]{16,128}"));
    }

    private Component toggleLabel() {
        return Component.literal(Wardrobe.preferences.shareLooks ? "Sharing on" : "Sharing off");
    }

    private void saveSettings() {
        var prefs = Wardrobe.preferences;
        String url = endpoint.getValue().strip();
        String key = token.getValue().strip();
        if (url.isEmpty() || SharedLooks.validEndpoint(url)) prefs.relayUrl = url;
        if (key.matches("[A-Za-z0-9._~-]{16,128}")) {
            prefs.relayToken = key;
            token.setValue("");
            token.setHint(Component.literal("Replace saved access key"));
        }
        Wardrobe.save();
        SharedLooks.reset();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xB0000000);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "[Local look] marks cosmetics shared through this relay.",
                width / 2, 29, 0xFFDDDDDD);
        graphics.drawCenteredString(font, "Unmarked gear follows the server. Use a trusted relay.",
                width / 2, 43, 0xFFDDDDDD);
        String hint = !endpoint.getValue().isBlank() && !SharedLooks.validEndpoint(endpoint.getValue().strip())
                ? "Use an HTTPS relay address" : !ready() ? "Enter the relay address and access key" : SharedLooks.status();
        graphics.drawCenteredString(font, hint, width / 2, advanced ? 150 : 94, 0xFFDDDDDD);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        saveSettings();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
