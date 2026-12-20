package island.wardrobe.hud;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static island.wardrobe.hud.HudLayout.*;

final class HudEditorScreen extends Screen {
    private final Screen parent;
    private Activity activity = IslandHud.active();
    private Panel selected = activity == Activity.FISHING ? Panel.CATCHES : Panel.KILLFEED;
    private boolean moving;
    private boolean resizing;
    private float grabX;
    private float grabY;
    private Bounds start;
    private Bounds dragOrigin;
    private Setting dragSetting;
    private float dragMouseX;
    private float dragMouseY;

    HudEditorScreen(Screen parent) {
        super(Component.literal("HUD layout"));
        this.parent = parent;
    }

    Activity activity() {
        return activity;
    }

    @Override
    protected void init() {
        layoutButtons();
    }

    private void layoutButtons() {
        clearWidgets();
        int x = toolbarLeft();
        int y = height - 46;
        var model = IslandHud.layout();
        for (int i = 0; i < Activity.values().length; i++) {
            Activity tab = Activity.values()[i];
            var widget = addRenderableWidget(Button.builder(Component.literal(tab.label), ignored -> {
                activity = tab;
                if (!model.get(activity, selected).visible()) {
                    selected = tab == Activity.FISHING ? Panel.CATCHES : Panel.KILLFEED;
                }
                if (!model.automatic) {
                    model.manual = activity;
                    IslandHud.save();
                }
                layoutButtons();
            }).bounds(x + i * 49, y, 47, 18).build());
            widget.active = tab != activity;
        }

        addRenderableWidget(Button.builder(Component.literal(model.automatic ? "Automatic" : "Manual"), ignored -> {
            model.automatic = !model.automatic;
            if (!model.automatic) model.manual = activity;
            IslandHud.save();
            layoutButtons();
        }).bounds(x + 147, y, 73, 18).build()).setTooltip(Tooltip.create(Component.literal(model.automatic
                ? "Switch layouts when your Island activity changes" : "Keep this layout until you choose another")));
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(x + 224, y, 48, 18).build());

        addRenderableWidget(Button.builder(Component.literal(selected.label + " ▾"), ignored -> {
            selected = Panel.values()[(selected.ordinal() + 1) % Panel.values().length];
            layoutButtons();
        }).bounds(x, y + 21, 137, 18).build()).setTooltip(Tooltip.create(Component.literal(
                "Click to select the next layer, or click a visible layer directly")));
        addRenderableWidget(Button.builder(Component.literal(setting().visible() ? "Hide" : "Show"), ignored -> {
            model.set(activity, selected, setting().visible(!setting().visible()));
            IslandHud.save();
            layoutButtons();
        }).bounds(x + 141, y + 21, 44, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Reset"), ignored -> {
            model.set(activity, selected, model.defaults(activity, selected).visible(setting().visible()));
            IslandHud.save();
            layoutButtons();
        }).bounds(x + 189, y + 21, 42, 18).build()).setTooltip(
                Tooltip.create(Component.literal("Restore the original position and size")));
    }

    private int toolbarLeft() {
        return (width - 272) / 2;
    }

    private Setting setting() {
        return IslandHud.layout().get(activity, selected);
    }

    private Bounds origin() {
        return IslandHud.origin(selected, width, height);
    }

    private Bounds selectedBounds() {
        return setting().target(origin(), width, height);
    }

    private void position(Bounds origin, Setting state, float x, float y, float zoom) {
        var moved = state.position(origin, width, height, x, y, zoom);
        IslandHud.layout().set(activity, selected, moved);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        for (var panel : Panel.values()) {
            var setting = IslandHud.layout().get(activity, panel);
            if (!setting.visible() && panel != selected) continue;
            var bounds = setting.target(IslandHud.origin(panel, width, height), width, height);
            int x = Math.round(bounds.x());
            int y = Math.round(bounds.y());
            int w = Math.max(1, Math.round(bounds.width()));
            int h = Math.max(1, Math.round(bounds.height()));
            graphics.fill(x, y, x + w, y + h, panel == selected ? 0x306893B8 : 0x28000000);
            if (panel == selected) {
                graphics.fill(x + w - 6, y + h - 6, x + w, y + h, 0xFFD8E6EF);
            }
            int labelY = y >= 10 ? y - 10 : y + 2;
            graphics.drawString(font, panel.label, x + 2, labelY,
                    panel == selected ? 0xFFFFFFFF : 0xFFBFC9D3);
        }
        int x = toolbarLeft();
        graphics.fill(x - 5, height - 50, x + 277, height - 3, 0xEB182737);
        graphics.drawCenteredString(font, Math.round(setting().scale() * 100) + "%", x + 252, height - 20, 0xFFE2ECF5);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT
                || (event.y() >= height - 50 && event.x() >= toolbarLeft() - 5 && event.x() < toolbarLeft() + 277)) {
            return false;
        }
        var bounds = selectedBounds();
        if (!bounds.contains(event.x(), event.y())) {
            for (var panel : Panel.values()) {
                var placement = IslandHud.layout().get(activity, panel);
                if (!placement.visible()) continue;
                var box = placement.target(IslandHud.origin(panel, width, height), width, height);
                if (box.contains(event.x(), event.y())) {
                    selected = panel;
                    bounds = box;
                    layoutButtons();
                    break;
                }
            }
        }
        if (!bounds.contains(event.x(), event.y())) return false;
        start = bounds;
        dragOrigin = origin();
        dragSetting = setting();
        dragMouseX = (float) event.x();
        dragMouseY = (float) event.y();
        grabX = dragMouseX - start.x();
        grabY = dragMouseY - start.y();
        resizing = grabX >= start.width() - 8 && grabY >= start.height() - 8;
        moving = !resizing;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (resizing) {
            float sx = (start.width() + (float) event.x() - dragMouseX) / dragOrigin.width();
            float sy = (start.height() + (float) event.y() - dragMouseY) / dragOrigin.height();
            float zoom = Math.abs(event.x() - dragMouseX) >= Math.abs(event.y() - dragMouseY) ? sx : sy;
            position(dragOrigin, dragSetting, start.x(), start.y(), zoom);
            return true;
        }
        if (moving) {
            position(dragOrigin, dragSetting, (float) event.x() - grabX, (float) event.y() - grabY, dragSetting.scale());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (moving || resizing) {
            moving = resizing = false;
            IslandHud.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        var bounds = selectedBounds();
        if (!bounds.contains(x, y) || vertical == 0) return super.mouseScrolled(x, y, horizontal, vertical);
        position(origin(), setting(), bounds.x(), bounds.y(), setting().scale() + (vertical > 0 ? .05F : -.05F));
        IslandHud.save();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int dx = event.key() == GLFW.GLFW_KEY_RIGHT ? 1 : event.key() == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        int dy = event.key() == GLFW.GLFW_KEY_DOWN ? 1 : event.key() == GLFW.GLFW_KEY_UP ? -1 : 0;
        if (dx == 0 && dy == 0) return super.keyPressed(event);
        int step = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : 5;
        var bounds = selectedBounds();
        position(origin(), setting(), bounds.x() + dx * step, bounds.y() + dy * step, setting().scale());
        IslandHud.save();
        return true;
    }

    @Override
    public void onClose() {
        IslandHud.save();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
