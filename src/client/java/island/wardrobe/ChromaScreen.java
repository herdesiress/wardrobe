package island.wardrobe;

import java.util.List;
import com.mojang.math.Transformation;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

final class ChromaScreen extends Screen {
    private final Screen parent;
    private final Identifier skin;
    private List<TridentChromas.Preset> presets = List.of();
    private int page;
    private int ticks;
    private int span;
    private int x;
    private int rows;
    private int nextRequest;
    private String input;
    private String status = "";
    private ItemStack icon;
    private ChromaPalette palette;
    private Button apply;
    private List<TridentChromas.Preset> visiblePresets = List.of();
    private ItemDisplayEntityRenderState weaponState;
    private ItemStack lastIcon;
    private int modelRevision;
    private float previousYaw = Float.NaN;
    private float weaponScale;
    private String shownName;
    private static final Vector3f PREVIEW_TRANSLATION = new Vector3f();
    private static final Quaternionf PREVIEW_ROTATION = new Quaternionf().rotationZ((float) Math.PI);
    private static final Quaternionf PREVIEW_CAMERA = new Quaternionf();
    private int previewLeft;
    private int previewRight;
    private EditBox colorInput;
    private float yaw = -0.48F;
    private boolean rotating;

    ChromaScreen(Screen parent, Identifier skin) {
        super(Component.literal("Weapon chroma"));
        this.parent = parent;
        this.skin = skin;
        palette = Wardrobe.chroma(skin);
        input = palette.serialize();
        icon = Wardrobe.preview(skin, palette);
    }

    @Override
    protected void init() {
        presets = TridentChromas.presets();
        rebuild();
    }

    private void rebuild() {
        boolean editing = colorInput != null && getFocused() == colorInput;
        int cursor = editing ? colorInput.getCursorPosition() : 0;
        clearWidgets();
        span = Math.min(300, width * 51 / 100);
        x = width - span - Math.max(10, width / 24);
        previewLeft = Math.max(10, width / 24);
        previewRight = x - Math.max(8, width / 32);
        shownName = font.plainSubstrByWidth(WardrobeScreen.cosmeticLabel(skin, Wardrobe.slot(skin.getPath())), span - 61);
        weaponState = null;
        rows = Math.max(1, (height - 149) / 21);
        int pages = Math.max(1, (presets.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        var custom = new EditBox(font, x, 50, span, 18, Component.literal("Four hex colors"));
        custom.setTooltip(Tooltip.create(Component.literal("Four RGB colors separated by commas, in channel order")));
        custom.setMaxLength(39);
        custom.setValue(input);
        colorInput = addRenderableWidget(custom);
        if (editing) {
            setFocused(custom);
            custom.setCursorPosition(Math.min(cursor, input.length()));
        }
        custom.setResponder(value -> {
            input = value;
            palette = ChromaPalette.parse(value);
            if (palette != null) icon = Wardrobe.preview(skin, palette);
            if (apply != null) apply.active = palette != null;
            status = palette == null ? "Enter four six-digit hex colors" : "";
        });

        int third = span / 3;
        button("Default", x, 72, third - 2, () -> choose(ChromaPalette.DEFAULT));
        var held = heldPalette();
        var copy = button("Copy held", x + third, 72, third - 2, () -> choose(held));
        copy.active = held != null;
        copy.setTooltip(Tooltip.create(Component.literal("Copy colors from a held weapon of this type")));
        button("Load Trident", x + third * 2, 72, span - third * 2, () -> {
            if (ticks < nextRequest) return;
            nextRequest = ticks + 100;
            status = TridentChromas.request() ? "Waiting for Trident presets"
                    : "Trident preset service unavailable or disabled";
        }).setTooltip(Tooltip.create(Component.literal("Uses Trident’s existing chroma service and connection preference")));

        int first = Math.min(presets.size(), rows * page);
        visiblePresets = presets.subList(first, Math.min(presets.size(), first + rows));
        for (int i = 0; i < visiblePresets.size(); i++) {
            var preset = visiblePresets.get(i);
            button(font.plainSubstrByWidth(preset.label(), span - 65), x, 95 + i * 21,
                    span - 59, () -> choose(preset.palette()));
        }
        if (pages > 1) {
            button("‹", x, height - 22, 20, () -> { page--; rebuild(); }).active = page > 0;
            button("›", x + 23, height - 22, 20, () -> { page++; rebuild(); }).active = page + 1 < pages;
        }
        button("Cancel", x + span - 105, height - 22, 50, this::onClose);
        apply = button("Apply", x + span - 52, height - 22, 52, () -> {
            Wardrobe.setChroma(skin, palette);
            onClose();
        });
        apply.active = palette != null;
    }

    private ChromaPalette heldPalette() {
        if (minecraft.player == null) return null;
        String slot = Wardrobe.slot(skin.getPath());
        var held = minecraft.player.getMainHandItem();
        if (!slot.equals(Wardrobe.weapon(held))) held = minecraft.player.getOffhandItem();
        if (!slot.equals(Wardrobe.weapon(held))) return null;
        var data = held.get(DataComponents.CUSTOM_MODEL_DATA);
        return data == null ? null : ChromaPalette.fromColors(data.colors());
    }

    private void choose(ChromaPalette choice) {
        if (choice == null) return;
        input = choice.serialize();
        palette = choice;
        icon = Wardrobe.preview(skin, choice);
        status = "";
        rebuild();
    }

    private Button button(String text, int left, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(text), ignored -> action.run())
                .bounds(left, y, width, 19).build());
    }

    @Override
    public void tick() {
        if (++ticks % 10 != 0) return;
        var available = TridentChromas.presets();
        if (!available.equals(presets)) {
            presets = available;
            if (palette != null) status = "";
            rebuild();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xAE000000);
        graphics.drawCenteredString(font, title, x + span / 2, 11, 0xFFFFFFFF);
        renderWeapon(graphics);
        graphics.drawString(font, shownName, x, 32, 0xFFE5E5E5);

        if (palette != null) swatches(graphics, palette, x + span - 50, 31);
        super.render(graphics, mouseX, mouseY, delta);
        for (int i = 0; i < visiblePresets.size(); i++) {
            swatches(graphics, visiblePresets.get(i).palette(), x + span - 51, 100 + i * 21);
        }
        String hint = !status.isEmpty() ? status : presets.isEmpty() ? "Use hex colors or load Trident presets" : "";
        if (!hint.isEmpty()) {
            graphics.drawCenteredString(font, font.plainSubstrByWidth(hint, span),
                    x + span / 2, presets.isEmpty() ? 101 : height - 34, 0xFFDADADA);
        }
    }

    private void renderWeapon(GuiGraphics graphics) {
        if (minecraft == null || previewRight <= previewLeft || height < 60) return;
        if (weaponState == null || icon != lastIcon || modelRevision != Wardrobe.resourceRevision) {
            var state = new ItemDisplayEntityRenderState();
            state.entityType = EntityType.ITEM_DISPLAY;
            state.lightCoords = 0xF000F0;
            minecraft.getItemModelResolver().updateForTopItem(state.item, icon, ItemDisplayContext.NONE,
                    minecraft.level, null, 0);
            weaponState = state;
            lastIcon = icon;
            modelRevision = Wardrobe.resourceRevision;
            previousYaw = Float.NaN;
            if (state.item.isEmpty()) return;
            var bounds = state.item.getModelBoundingBox();
            double modelSize = Math.max(1, Math.sqrt(bounds.getXsize() * bounds.getXsize()
                    + bounds.getYsize() * bounds.getYsize() + bounds.getZsize() * bounds.getZsize()));
            weaponScale = (float) (Math.min(previewRight - previewLeft, height - 58) * 0.82 / modelSize);
        }
        if (weaponState.item.isEmpty()) return;
        if (previousYaw != yaw) {
            previousYaw = yaw;
            var center = weaponState.item.getModelBoundingBox().getCenter();
            var rotation = new Quaternionf().rotationX(0.12F).rotateY(yaw).rotateZ(-0.19F);
            var translation = new Vector3f((float) -center.x, (float) -center.y, (float) -center.z).rotate(rotation);
            var transform = new Transformation(translation, rotation, new Vector3f(1), new Quaternionf());
            weaponState.renderState = new Display.RenderState(Display.GenericInterpolator.constant(transform),
                    Display.BillboardConstraints.FIXED, 0xF000F0, Display.FloatInterpolator.constant(0),
                    Display.FloatInterpolator.constant(0), -1);
        }
        graphics.submitEntityRenderState(weaponState, weaponScale, PREVIEW_TRANSLATION, PREVIEW_ROTATION,
                PREVIEW_CAMERA, previewLeft, 22, previewRight, height - 29);
        graphics.drawCenteredString(font, "Drag to rotate", (previewLeft + previewRight) / 2, height - 22, 0xFFCCCCCC);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && event.x() >= previewLeft && event.x() < previewRight
                && event.y() >= 22 && event.y() < height - 29) {
            rotating = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!rotating) return super.mouseDragged(event, dx, dy);
        yaw = Mth.wrapDegrees((yaw + (float) dx * 0.024F) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!rotating || event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return super.mouseReleased(event);
        rotating = false;
        return true;
    }

    private void swatches(GuiGraphics graphics, ChromaPalette sample, int left, int y) {
        for (int i = 0; i < sample.colors().size(); i++) {
            graphics.fill(left + 12 * i, y, left + 12 * i + 10, y + 10, sample.colors().get(i));
        }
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
