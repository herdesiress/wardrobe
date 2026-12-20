package island.wardrobe;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class IslandConvenienceScreen extends Screen {
    private final Screen parent;
    private int top;

    IslandConvenienceScreen(Screen parent) {
        super(Component.literal("Island QoL"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        top = Math.max(4, (height - 177) / 2);
        int span = Math.min(210, width - 16);
        int left = (width - span) / 2;
        int y = top + 20;
        for (var feature : IslandConveniences.Feature.values()) {
            var toggle = addRenderableWidget(Button.builder(label(feature), button -> {
                if (!Wardrobe.preferences.conveniences.remove(feature)) Wardrobe.preferences.conveniences.add(feature);
                Wardrobe.save();
                button.setMessage(label(feature));
            }).bounds(left, y, span, 18).build());
            toggle.setTooltip(Tooltip.create(Component.literal(feature.description)));
            y += 22;
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(width / 2 - 32, y, 64, 18).build());
    }

    private static Component label(IslandConveniences.Feature feature) {
        return Component.literal(feature.label + (IslandConveniences.enabled(feature) ? " on" : " off"));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x9C000000);
        graphics.drawCenteredString(font, title, width / 2, top + 4, 0xFFFFFFFF);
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
