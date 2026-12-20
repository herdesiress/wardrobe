package island.wardrobe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class LocalLookContext {
    private LocalLookContext() {}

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
