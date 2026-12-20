package island.wardrobe;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Objects;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public final class WeaponSkinRender {
    private record Binding(LivingEntity entity, ItemStack held, ItemStack visual) {}

    private record Visual(Identifier skin, ChromaPalette palette, int count, ChargedProjectiles projectiles,
                          ItemEnchantments enchantments, ItemStack stack) {}
    private static final IdentityHashMap<ItemStack, Visual> VISIBLE = new IdentityHashMap<>();
    private static final int MAX_VISUALS = 64;
    private static final Set<ItemStack> PREVIEW_STACKS = Collections.newSetFromMap(new WeakHashMap<>());

    private static final ThreadLocal<Binding> CURRENT = new ThreadLocal<>();

    private WeaponSkinRender() {}

    static void applyModel(ItemStack stack, Identifier model, ChromaPalette palette) {
        stack.set(DataComponents.ITEM_MODEL, model);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, palette.modelData());
    }

    static ItemStack previewStack(ItemStack stack) {
        PREVIEW_STACKS.add(stack);
        return stack;
    }

    public static boolean isPreviewStack(ItemStack stack) {
        return PREVIEW_STACKS.contains(stack);
    }

    public static ItemStack visual(ItemStack held, Identifier skin) {
        return visual(held, skin, ChromaPalette.DEFAULT);
    }

    public static ItemStack visual(ItemStack held, Identifier skin, ChromaPalette palette) {
        var projectiles = held.get(DataComponents.CHARGED_PROJECTILES);
        var enchantments = held.get(DataComponents.ENCHANTMENTS);
        var cached = VISIBLE.get(held);
        int count = held.getCount();
        if (cached != null && cached.count() == count && cached.skin().equals(skin) && cached.palette().equals(palette)
                && Objects.equals(cached.projectiles(), projectiles) && Objects.equals(cached.enchantments(), enchantments)) {
            return cached.stack();
        }
        var visual = new ItemStack(held.getItem(), count);
        if (projectiles != null) visual.set(DataComponents.CHARGED_PROJECTILES, projectiles);
        if (enchantments != null) visual.set(DataComponents.ENCHANTMENTS, enchantments);
        applyModel(visual, skin, palette);
        if (VISIBLE.size() >= MAX_VISUALS && cached == null) VISIBLE.clear();
        VISIBLE.put(held, new Visual(skin, palette, count, projectiles, enchantments, visual));
        return visual;
    }

    static void reset() {
        VISIBLE.clear();
    }

    public static void render(LivingEntity entity, ItemStack held, ItemStack visual, Runnable draw) {
        var previous = CURRENT.get();
        CURRENT.set(new Binding(entity, held, visual));
        try {
            draw.run();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    public static ItemStack useItemFor(LivingEntity entity, ItemStack evaluated) {
        var inUse = entity.getUseItem();
        var binding = CURRENT.get();
        if (binding != null && binding.entity == entity && binding.held == inUse && binding.visual == evaluated) {
            return binding.visual;
        }
        return inUse;
    }
}
