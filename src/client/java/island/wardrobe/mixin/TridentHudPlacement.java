package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import island.wardrobe.hud.IslandHud;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = "com.noxcrew.sheeplib.dialog.Dialog", remap = false)
abstract class TridentHudPlacement {
    @WrapMethod(method = "method_48579", remap = false)
    private void placeTridentDialog(GuiGraphics graphics, int x, int y, float delta, Operation<Void> original) {
        var transform = IslandHud.dialog(this, true);
        if (transform == null || !transform.changed()) {
            if (transform == null || transform.visible()) original.call(graphics, x, y, delta);
            return;
        }
        if (!transform.visible()) return;
        var matrix = graphics.pose();
        matrix.pushMatrix();
        try {
            transform.apply(graphics);
            original.call(graphics, (int) transform.originalX(x), (int) transform.originalY(y), delta);
        } finally {
            matrix.popMatrix();
        }
    }

    @WrapMethod(method = "method_25402", remap = false)
    private boolean clickTridentDialog(MouseButtonEvent event, boolean doubleClick, Operation<Boolean> original) {
        var transform = IslandHud.dialog(this, false);
        if (transform == null) return original.call(event, doubleClick);
        return transform.visible() && original.call(islandWardrobe$originalEvent(transform, event), doubleClick);
    }

    @WrapMethod(method = "method_25406", remap = false)
    private boolean releaseTridentDialog(MouseButtonEvent event, Operation<Boolean> original) {
        var transform = IslandHud.dialog(this, false);
        if (transform == null) return original.call(event);
        return transform.visible() && original.call(islandWardrobe$originalEvent(transform, event));
    }

    @WrapMethod(method = "method_25403", remap = false)
    private boolean dragTridentDialog(MouseButtonEvent event, double dx, double dy, Operation<Boolean> original) {
        var transform = IslandHud.dialog(this, false);
        if (transform == null) return original.call(event, dx, dy);
        return transform.visible() && original.call(islandWardrobe$originalEvent(transform, event),
                dx / transform.scale(), dy / transform.scale());
    }

    @WrapMethod(method = "method_25401", remap = false)
    private boolean scrollTridentDialog(double x, double y, double dx, double dy, Operation<Boolean> original) {
        var transform = IslandHud.dialog(this, false);
        if (transform == null) return original.call(x, y, dx, dy);
        return transform.visible() && original.call(transform.originalX(x), transform.originalY(y), dx, dy);
    }

    @Unique
    private MouseButtonEvent islandWardrobe$originalEvent(IslandHud.Transform transform, MouseButtonEvent event) {
        if (!transform.changed()) return event;
        return new MouseButtonEvent(transform.originalX(event.x()), transform.originalY(event.y()), event.buttonInfo());
    }
}
