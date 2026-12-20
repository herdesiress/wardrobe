package island.wardrobe;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleResourceReloader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.ItemTags;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.HashSet;

public final class Wardrobe implements ClientModInitializer {
    static final String PREFIX = "island_cosmetics/";
    private static final String WEAPON_DIRECTORY = PREFIX + "weapon_skins";
    private static final String WEAPON_PREFIX = WEAPON_DIRECTORY + "/";
    private static Set<String> packWeaponSlots = Set.of();
    private static final Map<Item, String> inferredWeaponSlots = new HashMap<>();
    static final Properties choices = new Properties();
    static final WardrobePreferences preferences = new WardrobePreferences();
    private static final String PLACEMENT_PREFIX = "placement.";
    private static final Map<Identifier, CosmeticPlacement> placements = new HashMap<>();
    private static boolean placementDirty;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("island-wardrobe.properties");
    static int resourceRevision;
    private static net.minecraft.client.player.LocalPlayer lastSelectionPlayer;
    private static int lastSelectionRevision = -1;
    private static int selectionRetryTicks;
    private static int selectionRetries;
    public static boolean active;
    public static ItemStack hat = ItemStack.EMPTY;
    public static ItemStack accessory = ItemStack.EMPTY;
    public static ItemStack crouchingHat = ItemStack.EMPTY;
    public static ItemStack crouchingAccessory = ItemStack.EMPTY;
    public static ItemStack back = ItemStack.EMPTY;
    public static ItemStack crouchingBack = ItemStack.EMPTY;
    private static final Map<String, Identifier> models = new HashMap<>();
    private static final java.util.Set<String> observedOverrides = new java.util.HashSet<>();
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("Island Wardrobe");

    public static boolean replacesAttached(net.minecraft.world.entity.Entity entity, ItemStack stack) {
        String slot = cosmeticSlot(stack);
        if (!(slot.equals("hat") || slot.equals("back") || slot.equals("accessory"))) return false;
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null) return false;
        for (var vehicle = entity.getVehicle(); vehicle != null; vehicle = vehicle.getVehicle()) {
            if (vehicle == player) {
                if (!active || !LocalLookContext.viewingSelf(client) || modelFor(slot) == null) return false;
                if (observedOverrides.add(slot)) LOGGER.info("Replaced attached Island cosmetic in slot {}", slot);
                return true;
            }
            if (SharedLooks.model(vehicle, slot) != null) return true;
        }
        return false;
    }

    static void refreshSelections(Minecraft client) {
        var resources = client.getResourceManager();
        if (packWeaponSlots.isEmpty() && resources.getNamespaces().contains("mcc")) refreshWeaponFamilies(resources);
        refreshSelections(resources);
    }

    private static void refreshSelections(ResourceManager resources) {
        models.clear();
        LocalLookContext.clearGuiObservations();
        hat = ItemStack.EMPTY;
        accessory = ItemStack.EMPTY;
        for (String slot : choices.stringPropertyNames()) {
            Identifier id = Identifier.tryParse(choices.getProperty(slot));
            if (id == null || !catalogModel(id)
                    || !slot(id.getPath()).equals(slot) || !canEquip(id, slot)) continue;
            var selected = "back".equals(slot) ? backWearableModel(resources, id) : id;
            if (resources.getResource(selected.withPath(path -> "items/" + path + ".json")).isPresent()) {
                models.put(slot, selected);
                if (!selected.equals(id)) choices.setProperty(slot, selected.toString());
            }
        }
        hat = poseVariant(resources, models.get("hat"), "hat", false);
        crouchingHat = poseVariant(resources, models.get("hat"), "hat", true);
        accessory = poseVariant(resources, models.get("accessory"), "accessory", false);
        crouchingAccessory = poseVariant(resources, models.get("accessory"), "accessory", true);
        back = poseVariant(resources, models.get("back"), "back", false);
        crouchingBack = poseVariant(resources, models.get("back"), "back", true);
        active = preferences.overrides && !models.isEmpty();
    }

    private static void reconcileSelections(Minecraft client) {
        var player = client.player;
        if (player == null) return;
        if (lastSelectionPlayer != player || lastSelectionRevision != resourceRevision) {
            lastSelectionPlayer = player;
            lastSelectionRevision = resourceRevision;
            refreshSelections(client);
            selectionRetries = models.size() < choices.size() ? 2 : 0;
            selectionRetryTicks = 20;
            return;
        }
        if (selectionRetries == 0 || --selectionRetryTicks > 0) return;
        selectionRetries--;
        selectionRetryTicks = 40;
        refreshSelections(client);
        if (models.size() >= choices.size()) selectionRetries = 0;
    }

    @Override
    public void onInitializeClient() {
        IslandTools.register();
        IslandActivity.register();
        SharedLooks.register();
        WardrobeUpdates.register();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> KillEffects.register());
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloader(
                Identifier.fromNamespaceAndPath("island_wardrobe", "equipped_models"), new SimpleResourceReloader<Void>() {
                    @Override
                    protected Void prepare(PreparableReloadListener.SharedState state) {
                        return null;
                    }

                    @Override
                    protected void apply(Void ignored, PreparableReloadListener.SharedState state) {
                        refreshWeaponFamilies(state.resourceManager());
                        refreshSelections(state.resourceManager());
                        WeaponSkinRender.reset();
                        resourceRevision++;
                    }
                });
        island.wardrobe.hud.IslandHud.register();
        if (Files.isRegularFile(FILE)) {
            try (var input = Files.newInputStream(FILE)) {
                var saved = new Properties();
                saved.load(input);
                preferences.load(saved);
                for (String key : saved.stringPropertyNames()) {
                    if (key.startsWith(WardrobePreferences.PREFIX)) continue;
                    String value = saved.getProperty(key);
                    if (!key.startsWith(PLACEMENT_PREFIX)) {
                        choices.setProperty(key, value);
                        continue;
                    }
                    var id = Identifier.tryParse(key.substring(PLACEMENT_PREFIX.length()));
                    if (id != null && id.getPath().startsWith(PREFIX)) {
                        setPlacement(id, CosmeticPlacement.read(value, CosmeticPlacement.defaultFor(id)));
                    }
                }
                placementDirty = false;
            } catch (IOException | IllegalArgumentException error) {
                LoggerFactory.getLogger("Island Wardrobe").warn("Could not load wardrobe settings", error);
            }
        }
        SharedLooks.loadRelayDefaults();
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("island_wardrobe", "general"));
        var toolsKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.island_wardrobe.open_tools",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F8, category));
        var wardrobeKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.island_wardrobe.open_wardrobe",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F9, category));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> lastSelectionPlayer = null);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            lastSelectionPlayer = null;
            selectionRetries = 0;
            observedOverrides.clear();
            WeaponSkinRender.reset();
            models.clear();
            hat = crouchingHat = ItemStack.EMPTY;
            accessory = crouchingAccessory = ItemStack.EMPTY;
            back = crouchingBack = ItemStack.EMPTY;
            active = false;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            reconcileSelections(client);
            boolean openTools = toolsKey.consumeClick();
            boolean openWardrobe = wardrobeKey.consumeClick();
            if (client.screen != null || client.player == null) return;
            if (openTools) {
                client.setScreen(new IslandToolsScreen(null));
            } else if (openWardrobe) {
                client.setScreen(new WardrobeScreen());
            }
        });
    }

    static void save() {
        Path staged = null;
        try {
            Files.createDirectories(FILE.getParent());
            staged = Files.createTempFile(FILE.getParent(), "wardrobe-", ".tmp");
            var saved = new Properties();
            saved.putAll(choices);
            preferences.store(saved);
            placements.forEach((id, placement) -> saved.setProperty(PLACEMENT_PREFIX + id, placement.serialize()));
            try (var output = Files.newOutputStream(staged)) {
                saved.store(output, null);
            }
            try {
                Files.move(staged, FILE, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(staged, FILE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            placementDirty = false;
        } catch (IOException error) {
            LOGGER.warn("Could not save wardrobe settings", error);
        } finally {
            if (staged != null) {
                try {
                    Files.deleteIfExists(staged);
                } catch (IOException error) {
                    LOGGER.warn("Could not remove temporary wardrobe settings", error);
                }
            }
        }
    }

    static void toggleOverrides() {
        preferences.overrides = !preferences.overrides;
        active = preferences.overrides && !models.isEmpty();
        save();
    }

    static boolean saveOutfit(String name) {
        var selected = new HashMap<String, String>();
        var adjusted = new HashMap<String, String>();
        if (choices.isEmpty()) return false;
        for (String slot : choices.stringPropertyNames()) {
            String value = choices.getProperty(slot);
            var id = Identifier.tryParse(value);
            if (id == null || !catalogModel(id)
                    || !slot(id.getPath()).equals(slot) || !canEquip(id, slot)) continue;
            selected.put(slot, value);
            adjusted.put(value, placement(id).serialize());
        }
        if (selected.isEmpty() || !preferences.saveOutfit(name, new WardrobePreferences.Outfit(selected, adjusted))) {
            return false;
        }
        save();
        return true;
    }

    static void applyOutfit(Minecraft client, String name) {
        var outfit = preferences.outfit(name);
        if (outfit == null) return;
        rememberLook();
        choices.clear();
        outfit.models().forEach(choices::setProperty);
        outfit.placements().forEach((model, value) -> {
            var id = Identifier.tryParse(model);
            if (id != null) setPlacement(id, CosmeticPlacement.read(value, CosmeticPlacement.defaultFor(id)));
        });
        refreshSelections(client);
        save();
    }

    public static CosmeticPlacement placement(Identifier id) {
        var saved = placements.get(id);
        return saved == null ? CosmeticPlacement.defaultFor(id) : saved;
    }

    static void setPlacement(Identifier id, CosmeticPlacement placement) {
        if (placement.equals(CosmeticPlacement.defaultFor(id))) placements.remove(id);
        else placements.put(id, placement);
        placementDirty = true;
    }

    static void savePlacement() {
        if (placementDirty) save();
    }

    static ItemStack poseVariant(Minecraft client, Identifier base, String slot, boolean crouching) {
        return poseVariant(client.getResourceManager(), base, slot, crouching);
    }

    private static ItemStack poseVariant(ResourceManager resources, Identifier base, String slot, boolean crouching) {
        if (slot.equals("back")) {
            var wearable = backWearableModel(resources, base);
            return crouching ? resolveVariant(resources, wearable, "_sneak_3rp", "_sneak", "_3rp", "")
                    : resolveVariant(resources, wearable, "_3rp", "");
        }
        return crouching ? resolveVariant(resources, base, "_sneak", "") : resolveVariant(resources, base, "");
    }

    static Identifier backWearableModel(ResourceManager resources, Identifier id) {
        if (id == null) return null;
        String path = id.getPath();
        int slash = path.lastIndexOf('/');
        String leaf = path.substring(slash + 1);
        if (!leaf.equals("mastery_gate") && !leaf.endsWith("_mastery_gate")) return id;
        String wearable = leaf.equals("mastery_gate") ? "default"
                : leaf.substring(0, leaf.length() - "_mastery_gate".length());
        var candidate = id.withPath(path.substring(0, slash + 1) + wearable);
        return resources.getResource(candidate.withPath(value -> "items/" + value + ".json")).isPresent()
                ? candidate : id;
    }

    private static ItemStack resolveVariant(ResourceManager resources, Identifier base, String... suffixes) {
        if (base == null) return ItemStack.EMPTY;
        for (String suffix : suffixes) {
            var variant = base.withPath(path -> path + suffix);
            if (resources.getResource(variant.withPath(path -> "items/" + path + ".json")).isPresent()) {
                return preview(variant);
            }
        }
        return ItemStack.EMPTY;
    }

    static Identifier itemModelId(Identifier resource) {
        String path = resource.getPath();
        return resource.withPath(path.substring("items/".length(), path.length() - ".json".length()));
    }

    private static void refreshWeaponFamilies(ResourceManager resources) {
        var families = new HashSet<String>();
        resources.listResources("items/" + WEAPON_DIRECTORY,
                id -> id.getNamespace().equals("mcc")
                        && id.getPath().endsWith(".json"))
                .keySet().forEach(resource -> {
                    String slot = slot(itemModelId(resource).getPath());
                    if (!slot.isEmpty()) families.add(slot);
                });
        packWeaponSlots = Set.copyOf(families);
        inferredWeaponSlots.clear();
    }

    private static String inferWeaponFamily(Item item) {
        var id = BuiltInRegistries.ITEM.getKey(item);
        if (!id.getNamespace().equals("minecraft")) return "";
        String path = id.getPath();
        return packWeaponSlots.stream()
                .filter(family -> {
                    String singular = family.endsWith("s") ? family.substring(0, family.length() - 1) : family;
                    return path.equals(singular) || path.endsWith("_" + singular);
                }).max(java.util.Comparator.comparingInt(String::length).thenComparing(java.util.Comparator.naturalOrder()))
                .orElse("");
    }

    static boolean catalogModel(Identifier id) {
        return id.getNamespace().equals("mcc")
                && id.getPath().startsWith(PREFIX);
    }

    static boolean canEquip(Identifier id, String slot) {
        return switch (slot) {
            case "hat", "accessory", "back" -> true;
            case "aura", "trail" -> false;
            default -> !slot.isEmpty() && id.getPath().startsWith(WEAPON_PREFIX);
        };
    }

    static String slot(String path) {
        if (!path.startsWith(PREFIX)) return "";
        int firstSlash = path.indexOf('/', PREFIX.length());
        if (firstSlash < 0 || firstSlash + 1 >= path.length()) return "";
        String category = path.substring(PREFIX.length(), firstSlash);
        return switch (category) {
            case "weapon_skins", "general", "faction" -> {
                int nextSlash = path.indexOf('/', firstSlash + 1);
                if (nextSlash < 0) yield "";
                yield switch (path.substring(firstSlash + 1, nextSlash)) {
                    case "hat", "hats", "hair" -> "hat";
                    case "backs", "cloaks" -> "back";
                    case "accessories" -> "accessory";
                    default -> path.substring(firstSlash + 1, nextSlash);
                };
            }
            case "special" -> {
                String asset = path.substring(firstSlash + 1);
                if (asset.startsWith("hat/") || asset.startsWith("pride/flower_crown_")) yield "hat";
                if (asset.startsWith("pride/heart_wand_")) yield "accessory";
                yield "";
            }
            case "auras", "auras_variant", "aura" -> "aura";
            case "hats" -> "hat";
            case "backs", "cloaks" -> "back";
            case "accessory_special", "accessories" -> "accessory";
            case "trails", "trails_variant", "trail" -> "trail";
            default -> category;
        };
    }

    static Map<String, Identifier> sharedModels() {
        return Map.copyOf(models);
    }

    private record LookSnapshot(Map<Object, Object> choices, Map<Identifier, CosmeticPlacement> placements,
                                String effect, WardrobePreferences.EffectMode mode, Map<String, String> links) {}
    private static LookSnapshot previousLook;

    static void rememberLook() {
        previousLook = new LookSnapshot(Map.copyOf(choices), Map.copyOf(placements),
                preferences.killEffect, preferences.effectMode, Map.copyOf(preferences.killEffectBySkin));
    }

    static boolean canUndoLook() {
        return previousLook != null;
    }

    static void undoLook(Minecraft client) {
        var before = previousLook;
        if (before == null) return;
        previousLook = null;
        choices.clear();
        choices.putAll(before.choices());
        placements.clear();
        placements.putAll(before.placements());
        preferences.killEffect = before.effect();
        preferences.effectMode = before.mode();
        preferences.killEffectBySkin.clear();
        preferences.killEffectBySkin.putAll(before.links());
        refreshSelections(client);
        save();
    }

    public static Identifier modelFor(String slot) {
        return models.get(slot);
    }

    static boolean selected(String slot, Identifier id) {
        return id.toString().equals(choices.getProperty(slot));
    }

    public static String cosmeticSlot(ItemStack stack) {
        var model = stack.get(DataComponents.ITEM_MODEL);
        if (model == null || !model.getNamespace().equals("mcc") || !model.getPath().startsWith(PREFIX)) return "";
        return slot(model.getPath());
    }

    public static boolean canReplaceAccessory(ItemStack stack) {
        return stack.isEmpty() || cosmeticSlot(stack).equals("accessory");
    }

    static boolean isWeaponSlot(String slot) {
        return packWeaponSlots.contains(slot) || knownWeaponItem(slot) != Items.AIR;
    }

    static ItemStack weaponIcon(String slot) {
        return WeaponSkinRender.previewStack(new ItemStack(previewWeaponItem(slot)));
    }

    static void unequipWeapon(Minecraft client, String slot) {
        var id = Identifier.tryParse(choices.getProperty(slot, ""));
        if (id == null || !catalogModel(id) || !id.getPath().startsWith(WEAPON_PREFIX)
                || !slot(id.getPath()).equals(slot)) return;
        rememberLook();
        choices.remove(slot);
        refreshSelections(client);
        save();
    }

    private static Item previewWeaponItem(String slot) {
        var known = knownWeaponItem(slot);
        return known == Items.AIR && packWeaponSlots.contains(slot) ? Items.PAPER : known;
    }

    private static Item knownWeaponItem(String slot) {
        return switch (slot) {
            case "swords" -> Items.DIAMOND_SWORD;
            case "axes" -> Items.DIAMOND_AXE;
            case "bows", "short_bows" -> Items.BOW;
            case "crossbows", "heavy_crossbows" -> Items.CROSSBOW;
            case "daggers" -> Items.DIAMOND_SWORD;
            case "tridents" -> Items.TRIDENT;
            case "fishing_rods" -> Items.FISHING_ROD;
            case "maces" -> Items.MACE;
            case "spears" -> Items.IRON_SPEAR;
            default -> Items.AIR;
        };
    }

    static void previewHeldWeapon(net.minecraft.client.player.LocalPlayer player,
                                  net.minecraft.client.renderer.entity.state.AvatarRenderState state, String slot, Identifier id) {
        if (id == null || !isWeaponSlot(slot)) return;
        var main = player.getMainHandItem();
        var off = player.getOffhandItem();
        boolean offhand = !slot.equals(weapon(main)) && slot.equals(weapon(off));
        var held = offhand ? off : slot.equals(weapon(main)) ? main : new ItemStack(previewWeaponItem(slot));
        var stack = WeaponSkinRender.visual(held, id, chroma(id));
        var resolver = Minecraft.getInstance().getItemModelResolver();
        boolean right = (state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT) != offhand;
        var itemState = right ? state.rightHandItemState : state.leftHandItemState;
        var context = right ? net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                : net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        resolver.updateForTopItem(itemState, stack, context, player.level(), null, 0);
        PlacedItem.apply(itemState, placement(id));
    }

    static void previewCosmetic(net.minecraft.client.player.LocalPlayer player,
                                net.minecraft.client.renderer.entity.state.AvatarRenderState state,
                                String slot, ItemStack stack, Identifier id) {
        var resolver = Minecraft.getInstance().getItemModelResolver();
        var head = net.minecraft.world.item.ItemDisplayContext.HEAD;
        switch (slot) {
            case "back" -> {
                var backState = (BackRenderState) state;
                resolver.updateForLiving(backState.wardrobeCreateBack(), stack, head, player);
                backState.wardrobeBackPlacement(placement(id));
            }
            case "hat" -> {
                state.wornHeadType = null;
                state.wornHeadProfile = null;
                resolver.updateForLiving(state.headItem, stack, head, player);
                PlacedItem.apply(state.headItem, placement(id));
            }
            case "accessory" -> {
                if (state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT) {
                    resolver.updateForLiving(state.leftHandItemState, stack,
                            net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
                    PlacedItem.apply(state.leftHandItemState, placement(id));
                } else {
                    resolver.updateForLiving(state.rightHandItemState, stack,
                            net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
                    PlacedItem.apply(state.rightHandItemState, placement(id));
                }
            }
        }
    }

    public static String weapon(ItemStack stack) {
        var model = stack.get(DataComponents.ITEM_MODEL);
        if (model != null && !model.getNamespace().equals("minecraft")) {
            if (!model.getNamespace().equals("mcc")) return "";
            String path = model.getPath();
            if (path.startsWith(WEAPON_PREFIX)) return slot(path);
            return switch (path) {
                case "island_items/heavy_crossbow" -> "heavy_crossbows";
                case "island_items/shortbow" -> "short_bows";
                case "island_items/dagger" -> "daggers";
                default -> "";
            };
        }
        if (stack.is(ItemTags.SWORDS)) return "swords";
        if (stack.is(ItemTags.AXES)) return "axes";
        if (stack.is(Items.BOW)) return "bows";
        if (stack.is(Items.CROSSBOW)) return "crossbows";
        if (stack.is(Items.TRIDENT)) return "tridents";
        if (stack.is(Items.FISHING_ROD)) return "fishing_rods";
        if (stack.is(Items.MACE)) return "maces";
        if (stack.is(ItemTags.SPEARS)) return "spears";
        return stack.isEmpty() || packWeaponSlots.isEmpty() ? ""
                : inferredWeaponSlots.computeIfAbsent(stack.getItem(), Wardrobe::inferWeaponFamily);
    }

    public static ChromaPalette chroma(Identifier id) {
        return preferences.chromas.getOrDefault(id.toString(), ChromaPalette.DEFAULT);
    }

    static void setChroma(Identifier id, ChromaPalette palette) {
        if (palette.equals(ChromaPalette.DEFAULT)) preferences.chromas.remove(id.toString());
        else preferences.chromas.put(id.toString(), palette);
        save();
    }

    static ItemStack preview(Identifier id) {
        return preview(id, chroma(id));
    }

    static ItemStack preview(Identifier id, ChromaPalette palette) {
        var stack = new ItemStack(Items.PAPER);
        WeaponSkinRender.applyModel(stack, id, palette);
        return WeaponSkinRender.previewStack(stack);
    }
}
