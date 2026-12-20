package island.wardrobe;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

final class KillEffectsScreen extends Screen {
    private final Screen parent;
    private final Identifier skin;
    private KillEffects.Effect selected;
    private List<KillEffects.Effect> effects = List.of();
    private List<ItemStack> icons = List.of();
    private int page;
    private int rows;
    private int panelX;
    private int panelWidth;
    private int previewTicks;
    private int resourceRevision;
    private String previewStatus = "";

    KillEffectsScreen(Screen parent, Identifier skin) {
        super(Component.literal("Kill effects"));
        this.parent = parent;
        this.skin = skin;
        var preferences = Wardrobe.preferences;
        selected = KillEffects.Effect.find(skin == null ? preferences.killEffect
                : preferences.killEffectBySkin.getOrDefault(skin.toString(), preferences.killEffect));
    }

    @Override
    protected void init() {
        String selectedId = selected == null ? null : selected.name();
        effects = KillEffects.availableEffects(minecraft);
        selected = KillEffects.Effect.find(selectedId);
        if (selected == null) {
            var preferences = Wardrobe.preferences;
            selected = KillEffects.Effect.find(skin == null ? preferences.killEffect
                    : preferences.killEffectBySkin.getOrDefault(skin.toString(), preferences.killEffect));
        }
        resourceRevision = Wardrobe.resourceRevision;
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        panelWidth = Math.min(300, Math.max(150, width * 43 / 100));
        panelX = Math.max(4, width - panelWidth - 10);
        int footer = height - 67;
        rows = Math.max(1, (footer - 58) / 22);
        int pages = Math.max(1, (effects.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        var visible = effects.stream().skip((long) page * rows).limit(rows).toList();
        icons = visible.stream().map(effect -> Wardrobe.preview(effect.icon)).toList();
        var preferences = Wardrobe.preferences;
        for (int row = 0; row < visible.size(); row++) {
            var effect = visible.get(row);
            String label = effect.label;
            if (effect.usesFallback()) label += " · Basic";
            if (effect.name().equals(preferences.killEffect)) label += "  ✓";
            if (skin != null && effect.name().equals(preferences.killEffectBySkin.get(skin.toString()))) label += "  Linked";
            int y = 53 + row * 22;
            button((effect == selected ? "›  " : "") + label, panelX + 22, y, panelWidth - 48, () -> {
                selected = effect;
                rebuild();
            });
            button(preferences.favorite(effect.icon.toString()) ? "★" : "☆", panelX + panelWidth - 22, y, 22, () -> {
                preferences.toggleFavorite(effect.icon.toString());
                save();
            });
        }
        int third = panelWidth / 3;
        boolean equipped = selected != null && selected.name().equals(preferences.killEffect);
        button(equipped ? "Unequip" : "Equip", panelX, footer, third - 2, () -> {
            Wardrobe.rememberLook();
            preferences.killEffect = equipped ? "" : selected.name();
            preferences.effectMode = WardrobePreferences.EffectMode.FIXED;
            save();
        }).active = selected != null;
        var linked = skin == null ? null : KillEffects.Effect.find(preferences.killEffectBySkin.get(skin.toString()));
        button(linked == selected && linked != null ? "Linked" : "Link selected",
                panelX + third, footer, third - 2, () -> {
                    Wardrobe.rememberLook();
                    preferences.killEffectBySkin.put(skin.toString(), selected.name());
                    save();
                }).active = skin != null && selected != null && selected != linked;
        button("Unlink skin", panelX + third * 2, footer, panelWidth - third * 2, () -> {
            Wardrobe.rememberLook();
            preferences.killEffectBySkin.remove(skin.toString());
            save();
        }).active = linked != null;
        var modes = WardrobePreferences.EffectMode.values();
        String[] labels = {"Fixed", "Shuffle all", "Favorites"};
        for (int i = 0; i < modes.length; i++) {
            var mode = modes[i];
            int cell = i == 2 ? panelWidth - third * 2 : third - 2;
            var modeButton = button((preferences.effectMode == mode ? "✓ " : "") + labels[i],
                    panelX + i * third, footer + 22,
                    cell, () -> {
                        Wardrobe.rememberLook();
                        preferences.effectMode = mode;
                        save();
                    });
            modeButton.active = preferences.effectMode != mode;
            if (i == 2) modeButton.setTooltip(Tooltip.create(Component.literal("Shuffle favorite kill effects")));
        }
        if (pages > 1) {
            button("‹", panelX, height - 23, 20, () -> { page--; rebuild(); }).active = page > 0;
            button("›", panelX + 22, height - 23, 20, () -> { page++; rebuild(); }).active = page + 1 < pages;
        }
        button("Preview", panelX + panelWidth - 104, height - 23, 57, this::preview)
                .active = selected != null && effects.contains(selected) && minecraft.level != null && previewTicks <= 24;
        button("Done", panelX + panelWidth - 43, height - 23, 43, this::onClose);
    }

    private Button button(String label, int x, int y, int width, Runnable action) {
        int available = Math.max(0, width - 8);
        String shown = font.width(label) <= available ? label
                : font.plainSubstrByWidth(label, Math.max(0, available - font.width("…"))) + "…";
        var button = addRenderableWidget(Button.builder(Component.literal(shown), ignored -> action.run())
                .bounds(x, y, width, 19).build());
        if (!shown.equals(label)) button.setTooltip(Tooltip.create(Component.literal(label)));
        return button;
    }

    private void preview() {
        if (KillEffects.preview(minecraft, selected)) {
            previewTicks = 34;
            previewStatus = "";
        } else {
            previewStatus = "Look toward an open spot and try again";
        }
        rebuild();
    }

    @Override
    public void tick() {
        if (resourceRevision != Wardrobe.resourceRevision) init();
        if (previewTicks > 0 && --previewTicks == 24) rebuild();
    }

    private void save() {
        Wardrobe.save();
        rebuild();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (previewTicks == 0) graphics.fill(0, 0, width, height, 0x8C000000);
        renderAnimationNotice(graphics);
        graphics.fill(panelX - 5, 7, panelX + panelWidth + 5, height - 1, 0xAA141820);
        graphics.drawCenteredString(font, title, panelX + panelWidth / 2, 14, 0xFFFFFFFF);
        var linked = skin == null ? null
                : KillEffects.Effect.find(Wardrobe.preferences.killEffectBySkin.get(skin.toString()));
        String hint = effects.isEmpty() ? "Load the Island resource pack"
                : skin == null ? "Open Effects from a weapon loadout to link a skin"
                : linked == null ? WardrobeScreen.cosmeticLabel(skin, Wardrobe.slot(skin.getPath())) + " has no link"
                : "Linked to " + linked.label;
        if (!previewStatus.isEmpty()) hint = previewStatus;
        graphics.drawCenteredString(font, font.plainSubstrByWidth(hint, panelWidth),
                panelX + panelWidth / 2, 32, 0xFFCCCCCC);
        super.render(graphics, mouseX, mouseY, delta);
        for (int i = 0; i < icons.size(); i++) graphics.renderItem(icons.get(i), panelX + 2, 54 + 22 * i);
    }

    private void renderAnimationNotice(GuiGraphics graphics) {
        int right = Math.max(49, Math.min(panelX - 12, 242));
        var notice = Component.literal("I cannot find animations, kill effects are VERY barebones until a fix is found.")
                .withStyle(Style.EMPTY.withColor(0xFFF3CB));
        var lines = font.split(notice, right - 20);
        int bottom = 15 + lines.size() * 10;
        graphics.fill(7, 7, right, bottom, 0xFFFFC75C);
        graphics.fill(8, 8, right - 1, bottom - 1, 0xEE751B1B);
        for (int index = 0; index < lines.size(); index++) {
            graphics.drawString(font, lines.get(index), 12, 11 + index * 10, 0xFFFFF3CB, true);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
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
