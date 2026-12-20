package island.wardrobe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class LocalLookContext {
    public enum Surface { HOTBAR, INVENTORY }

    private record GuiItem(Surface surface, ItemStack stack) {}
    private static GuiItem guiItem;
    private static final java.util.EnumMap<Surface, java.util.Set<String>> submitted =
            new java.util.EnumMap<>(Surface.class);

    private LocalLookContext() {}

    public static void renderInventoryStack(Surface surface, ItemStack stack, Runnable draw) {
        var previous = guiItem;
        guiItem = new GuiItem(surface, stack);
        try {
            draw.run();
        } finally {
            guiItem = previous;
        }
    }

    public static boolean renderingInventoryStack(ItemStack stack) {
        return guiItem != null && guiItem.stack() == stack;
    }

    static boolean renderingHotbarStack(ItemStack stack) {
        return renderingInventoryStack(stack) && guiItem.surface() == Surface.HOTBAR;
    }

    public static void guiSkinSubmitted(ItemStack stack, String slot) {
        if (renderingInventoryStack(stack)) {
            submitted.computeIfAbsent(guiItem.surface(), ignored -> new java.util.HashSet<>()).add(slot);
        }
    }

    static boolean observed(Surface surface, String slot) {
        return submitted.getOrDefault(surface, java.util.Set.of()).contains(slot);
    }

    static void clearGuiObservations() {
        submitted.clear();
    }

    public static boolean viewingSelf(Minecraft client) {
        var player = client.player;
        return player != null && !player.isSpectator() && client.getCameraEntity() == player;
    }

    public static ItemStack carriedByHand(LocalPlayer player, boolean mainHand) {
        var inventory = player.getInventory();
        return mainHand ? inventory.getNonEquipmentItems().get(inventory.getSelectedSlot())
                : player.getItemBySlot(EquipmentSlot.OFFHAND);
    }

    public static boolean ownsInventoryStack(LocalPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (player.getItemBySlot(EquipmentSlot.OFFHAND) == stack) return true;
        var inventory = player.getInventory().getNonEquipmentItems();
        for (int i = 0; i < inventory.size(); i++) {
            if (inventory.get(i) == stack) return true;
        }
        return false;
    }
}
