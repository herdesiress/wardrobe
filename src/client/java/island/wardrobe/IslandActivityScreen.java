package island.wardrobe;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class IslandActivityScreen extends Screen {
    private enum Tab {
        MATCHES("Matches"), DOJO("Dojo"), CRAFTING("Crafting");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private final Screen parent;
    private Tab tab = Tab.MATCHES;
    private List<String> lines = List.of();
    private Button previous;
    private Button next;
    private int page;
    private int rows;
    private int left;
    private int span;
    private int ticks;

    IslandActivityScreen(Screen parent) {
        super(Component.literal("Island activity"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        span = Math.min(360, width - 18);
        left = (width - span) / 2;
        rows = Math.max(1, (height - 72) / 16);
        int cell = span / 3;
        for (var item : Tab.values()) {
            var tabButton = addRenderableWidget(Button.builder(Component.literal(item.label), ignored -> {
                tab = item;
                page = 0;
                init();
            }).bounds(left + item.ordinal() * cell, 24, cell - 2, 18).build());
            tabButton.active = item != tab;
        }
        previous = addRenderableWidget(Button.builder(Component.literal("‹"), ignored -> {
            page--;
            refresh();
        }).bounds(left, height - 23, 20, 18).build());
        next = addRenderableWidget(Button.builder(Component.literal("›"), ignored -> {
            page++;
            refresh();
        }).bounds(left + 22, height - 23, 20, 18).build());
        if (tab != Tab.CRAFTING) {
            addRenderableWidget(Button.builder(toggleLabel(), button -> {
                if (tab == Tab.MATCHES) Wardrobe.preferences.matchRecap = !Wardrobe.preferences.matchRecap;
                else Wardrobe.preferences.dojoTimer = !Wardrobe.preferences.dojoTimer;
                Wardrobe.save();
                button.setMessage(toggleLabel());
            }).bounds(width / 2 - 53, height - 23, 106, 18).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(left + span - 44, height - 23, 44, 18).build());
        refresh();
    }

    private Component toggleLabel() {
        boolean matches = tab == Tab.MATCHES;
        boolean active = matches ? Wardrobe.preferences.matchRecap : Wardrobe.preferences.dojoTimer;
        return Component.literal((matches ? "Chat recap" : "Timer HUD") + (active ? " on" : " off"));
    }

    private void refresh() {
        lines = switch (tab) {
            case MATCHES -> IslandActivity.matchHistory();
            case DOJO -> IslandActivity.lastSplit().isEmpty() ? List.of("Start a Dojo run to record splits.")
                    : List.of(IslandActivity.lastSplit());
            case CRAFTING -> IslandCrafting.status();
        };
        if (lines.isEmpty()) lines = List.of("No completed matches this session.");
        int pages = Math.max(1, (lines.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        previous.visible = next.visible = pages > 1;
        previous.active = page > 0;
        next.active = page < pages - 1;
    }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) refresh();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x9C000000);
        graphics.drawCenteredString(font, title, width / 2, 9, 0xFFFFFFFF);
        for (int row = 0, index = page * rows; row < rows && index < lines.size(); row++, index++) {
            graphics.drawString(font, font.plainSubstrByWidth(lines.get(index), span - 8),
                    left + 4, 49 + row * 16, 0xFFE2E2E2);
        }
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
