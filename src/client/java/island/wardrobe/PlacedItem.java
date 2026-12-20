package island.wardrobe;

import net.minecraft.client.renderer.item.ItemStackRenderState;

public interface PlacedItem {
    void wardrobePlace(CosmeticPlacement placement);

    static void apply(ItemStackRenderState state, CosmeticPlacement placement) {
        if (state instanceof PlacedItem item) item.wardrobePlace(placement);
    }
}
