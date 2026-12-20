package island.wardrobe;

import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class WardrobeStatusScreen extends Screen {
    private final Screen parent;
    private List<String> slots = List.of();
    private int index;
    private int left;
    private int top;
    private int span;
    private List<String> lines = List.of();

    WardrobeStatusScreen(Screen parent) {
        super(Component.literal("Skin status"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        slots = Wardrobe.choices.stringPropertyNames().stream().filter(Wardrobe::isWeaponSlot).sorted().toList();
        if (minecraft.player != null) {
            String held = Wardrobe.weapon(minecraft.player.getMainHandItem());
            int heldIndex = slots.indexOf(held);
            if (heldIndex >= 0) index = heldIndex;
        }
        index = Math.clamp(index, 0, Math.max(0, slots.size() - 1));
        span = Math.min(320, width - 16);
        left = (width - span) / 2;
        top = Math.max(4, (height - 139) / 2);

        var cycle = addRenderableWidget(Button.builder(Component.literal(slotLabel()), button -> {
            index = (index + 1) % slots.size();
            button.setMessage(Component.literal(slotLabel()));
            lines = summary();
        }).bounds(left + 8, top + 24, span - 16, 19).build());
        cycle.active = slots.size() > 1;
        cycle.setTooltip(Tooltip.create(Component.literal("Cycle through your selected weapon skins")));
        var copy = addRenderableWidget(Button.builder(Component.literal("Copy report"), button -> {
            minecraft.keyboardHandler.setClipboard(report());
            button.setMessage(Component.literal("Copied"));
        }).bounds(left + 8, top + 110, (span - 22) / 2, 19).build());
        lines = summary();
        copy.setTooltip(Tooltip.create(Component.literal("Includes only mod version, pack availability, and skin render status")));
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(left + span / 2 + 3, top + 110, (span - 22) / 2, 19).build());
    }

    private String slotLabel() {
        return slots.isEmpty() ? "No weapon skin selected" : WardrobeScreen.titleCase(slots.get(index));
    }

    private String outcome(LocalLookContext.Surface surface) {
        if (slots.isEmpty()) return "No skin selected";
        if (!Wardrobe.preferences.overrides) return "Local Looks paused";
        String slot = slots.get(index);
        if (Wardrobe.modelFor(slot) == null) return "Model missing from loaded packs";
        var player = minecraft.player;
        if (player == null) return "Join a world to test";
        if (player.isSpectator()) return "Spectator mode";
        boolean matching = slot.equals(Wardrobe.weapon(player.getOffhandItem()));
        var items = player.getInventory().getNonEquipmentItems();
        int limit = surface == LocalLookContext.Surface.HOTBAR ? Math.min(9, items.size()) : items.size();
        for (int i = 0; i < limit && !matching; i++) {
            matching = slot.equals(Wardrobe.weapon(items.get(i)));
        }
        if (!matching) return "No matching weapon in this view";
        if (LocalLookContext.observed(surface, slot)) return "Skin submitted to renderer";
        return surface == LocalLookContext.Surface.HOTBAR
                ? "No override observed. Show hotbar first."
                : "No override observed. Open inventory first.";
    }

    private List<String> summary() {
        var resources = minecraft.getResourceManager().getNamespaces();
        return List.of("Hotbar — " + outcome(LocalLookContext.Surface.HOTBAR),
                "Inventory — " + outcome(LocalLookContext.Surface.INVENTORY),
                "Island assets " + (resources.contains("mcc") ? "present" : "absent"));
    }

    private String report() {
        var version = FabricLoader.getInstance().getModContainer("island_wardrobe").orElseThrow()
                .getMetadata().getVersion().getFriendlyString();
        return "Island Wardrobe " + version + "\n" + slotLabel() + "\n" + String.join("\n", summary());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x9C000000);
        graphics.fill(left, top, left + span, top + 139, 0xE1181818);
        graphics.drawCenteredString(font, title, width / 2, top + 9, 0xFFFFFFFF);
        for (int row = 0; row < lines.size(); row++) {
            graphics.drawString(font, font.plainSubstrByWidth(lines.get(row), span - 16),
                    left + 8, top + 54 + row * 15, 0xFFE3E3E3);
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
