package island.wardrobe;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

final class WeaponLoadoutsScreen extends Screen {
    private record Row(int y, String type, String skin, ItemStack icon) {}

    private final WardrobeScreen parent;
    private final List<String> catalogSlots;
    private final List<Row> visible = new ArrayList<>();
    private int page;
    private int panelWidth;
    private int panelX;

    WeaponLoadoutsScreen(WardrobeScreen parent, List<String> catalogSlots) {
        super(Component.literal("Weapon loadouts"));
        this.parent = parent;
        this.catalogSlots = catalogSlots;
    }

    @Override
    protected void init() {
        clearWidgets();
        visible.clear();
        var slots = new TreeSet<>(catalogSlots);
        Wardrobe.choices.stringPropertyNames().stream().filter(Wardrobe::isWeaponSlot).forEach(slots::add);
        panelWidth = Math.min(320, width - 20);
        panelX = (width - panelWidth) / 2;
        int rows = Math.max(1, (height - 62) / 27);
        int pages = Math.max(1, (slots.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        int y = 31;
        for (String slot : slots.stream().skip((long) page * rows).limit(rows).toList()) {
            String saved = Wardrobe.choices.getProperty(slot);
            Identifier loaded = Wardrobe.modelFor(slot);
            Identifier id = saved == null ? null : Identifier.tryParse(saved);
            String label = id == null ? "No skin equipped" : WardrobeScreen.cosmeticLabel(id, slot);
            if (saved != null && loaded == null) label += " (unavailable)";
            var icon = loaded == null ? Wardrobe.weaponIcon(slot) : Wardrobe.preview(loaded);
            visible.add(new Row(y, WardrobeScreen.titleCase(slot), label, icon));
            if (loaded != null) {
                int actionX = panelX + panelWidth - 159;
                addRenderableWidget(Button.builder(Component.literal("View"),
                        ignored -> parent.showWeapon(loaded)).bounds(actionX, y + 3, 41, 20).build());
                var effects = addRenderableWidget(Button.builder(Component.literal("Effects"),
                        ignored -> minecraft.setScreen(new KillEffectsScreen(this, loaded)))
                        .bounds(actionX + 44, y + 3, 47, 20).build());
                var link = KillEffects.Effect.find(Wardrobe.preferences.killEffectBySkin.get(loaded.toString()));
                if (link != null) effects.setTooltip(Tooltip.create(Component.literal("Linked to " + link.label)));
            }
            if (saved != null) {
                var remove = addRenderableWidget(Button.builder(Component.literal("Unequip"),
                        ignored -> {
                            Wardrobe.unequipWeapon(minecraft, slot);
                            parent.clearWeaponPreview(slot);
                            init();
                        }).bounds(panelX + panelWidth - 65, y + 3, 65, 20).build());
                remove.setTooltip(Tooltip.create(Component.literal("Unequip " + label)));
            }
            y += 27;
        }
        if (pages > 1) {
            pageButton("‹", panelX, -1).active = page > 0;
            pageButton("›", panelX + 28, 1).active = page + 1 < pages;
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(panelX + panelWidth - 52, height - 24, 52, 20).build());
    }

    private Button pageButton(String label, int x, int step) {
        return addRenderableWidget(Button.builder(Component.literal(label), ignored -> {
            page += step;
            init();
        }).bounds(x, height - 24, 25, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xAF000000);
        graphics.drawCenteredString(font, title, width / 2, 13, 0xFFFFFFFF);
        if (visible.isEmpty()) {
            graphics.drawCenteredString(font, "Load the Island resource pack to browse weapon skins",
                    width / 2, 39, 0xFFCCCCCC);
        }
        for (var row : visible) {
            graphics.renderItem(row.icon(), panelX + 1, row.y() + 5);
            graphics.drawString(font, row.type(), panelX + 23, row.y() + 3, 0xFFFFFFFF);
            graphics.drawString(font, font.plainSubstrByWidth(row.skin(), panelWidth - 187),
                    panelX + 23, row.y() + 14, 0xFFC9C9C9);
        }
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
