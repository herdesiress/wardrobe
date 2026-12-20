package island.wardrobe;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ChatTranslationScreen extends Screen {
    private static final List<String> CODES = List.of("", "en", "es", "fr", "de", "pt", "it", "nl", "pl", "ru",
            "uk", "tr", "ja", "ko", "zh-CN", "zh-TW", "ar", "hi", "id", "vi", "th");
    private final Screen parent;
    private int top;

    ChatTranslationScreen(Screen parent) {
        super(Component.literal("Chat translation"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int span = Math.min(244, width - 20);
        int x = (width - span) / 2;
        top = Math.max(5, (height - 126) / 2);
        var incoming = addRenderableWidget(Button.builder(label(true), ignored ->
                minecraft.setScreen(new LanguagePicker(this, true)))
                .bounds(x, top + 58, span / 2 - 2, 20).build());
        incoming.setTooltip(Tooltip.create(Component.literal("Show translated copies of other players’ messages")));
        var outgoing = addRenderableWidget(Button.builder(label(false), ignored ->
                minecraft.setScreen(new LanguagePicker(this, false)))
                .bounds(x + span / 2 + 2, top + 58, span / 2 - 2, 20).build());
        outgoing.setTooltip(Tooltip.create(Component.literal("Translate plain messages when you press Enter")));
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(width / 2 - 33, top + 89, 66, 20).build());
    }

    private static Component label(boolean incoming) {
        var preferences = Wardrobe.preferences;
        String code = incoming ? preferences.incomingLanguage : preferences.outgoingLanguage;
        return Component.literal((incoming ? "Incoming" : "Outgoing") + " · " + (code.isEmpty() ? "Off" : code));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xB0000000);
        graphics.drawCenteredString(font, title, width / 2, top + 8, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Enabled messages are sent to Google Translate.",
                width / 2, top + 27, 0xFFDDDDDD);
        graphics.drawCenteredString(font, "Source language is detected automatically.", width / 2, top + 40, 0xFFDDDDDD);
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

    private static final class LanguagePicker extends Screen {
        private final ChatTranslationScreen parent;
        private final boolean incoming;

        LanguagePicker(ChatTranslationScreen parent, boolean incoming) {
            super(Component.literal(incoming ? "Translate incoming chat into" : "Send chat in"));
            this.parent = parent;
            this.incoming = incoming;
        }

        @Override
        protected void init() {
            int span = Math.min(width - 16, 330);
            int cell = span / 3;
            int x = (width - span) / 2;
            for (int row = 0; row < CODES.size(); row++) {
                String code = CODES.get(row);
                String label = code.isEmpty() ? "Off" : java.util.Locale.forLanguageTag(code).getDisplayName(java.util.Locale.ENGLISH);
                addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label, cell - 10)), ignored -> {
                    if (incoming) Wardrobe.preferences.incomingLanguage = code;
                    else Wardrobe.preferences.outgoingLanguage = code;
                    Wardrobe.save();
                    onClose();
                }).bounds(x + row % 3 * cell, 24 + row / 3 * 19, cell - 2, 17).build());
            }
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            graphics.fill(0, 0, width, height, 0xB0000000);
            graphics.drawCenteredString(font, title, width / 2, 9, 0xFFFFFFFF);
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
}
