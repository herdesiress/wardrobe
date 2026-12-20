package island.wardrobe;

import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.List;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

final class WardrobeScreen extends Screen {
    private record Entry(Identifier id, String slot, String category, String name, String variant,
                         String label, String search, Identifier base) {
        static Entry from(Identifier id) {
            String[] segments = id.getPath().substring(Wardrobe.PREFIX.length()).split("/");
            String slot = Wardrobe.slot(id.getPath());
            String category = switch (slot) {
                case "hat" -> "Hats";
                case "back" -> "Back";
                case "accessory" -> "Accessories";
                default -> "Weapons";
            };
            String last = segments[segments.length - 1];
            int firstAsset = switch (segments[0]) {
                case "weapon_skins", "general", "faction", "special" -> 2;
                default -> 1;
            };
            boolean variant = segments.length > firstAsset + 1;
            String family = variant ? segments[segments.length - 2] : last;
            String name = switch (category) {
                case "Weapons" -> WeaponSkinNames.display(slot, family, titleCase(family));
                case "Hats" -> family.equals("arcane_anomaly_hat") ? "Witch Hat of Anomalies" : titleCase(family);
                default -> titleCase(family);
            };
            String version = variant && !last.equals("default") ? titleCase(last) : "";
            String label = version.isEmpty() || version.equals(name) ? name : name + " (" + version + ")";
            String path = id.getPath();
            Identifier base = category.equals("Weapons") && path.endsWith("/evolved")
                    ? id.withPath(path.substring(0, path.length() - "evolved".length()) + "default") : null;
            return new Entry(id, slot, category, name, version, label,
                    WeaponSkinNames.searchText(label + " " + slot + " " + path), base);
        }
    }

    private static final Pattern POSE_SUFFIX = Pattern.compile("(?:_sneak(?:_3rp)?|_3rp|_pulling_[0-9]+|_animation_[0-9]+)$");
    private static final Vector3f AVATAR_TRANSLATION = new Vector3f(0, 0.93F, 0);
    private static final Quaternionf AVATAR_ROTATION = new Quaternionf().rotationZ((float) Math.PI);
    private static final Quaternionf AVATAR_CAMERA = new Quaternionf();
    private record Catalog(int resources, List<Entry> entries, Map<Identifier, Entry> evolutions, List<String> weaponTypes) {}
    private static Catalog cachedCatalog;

    private static final List<String> CATEGORIES = List.of(
            "All", "Hats", "Back", "Accessories", "Weapons", "Equipped", "Favorites", "Recent", "Outfits");
    private static final int WEAPONS = 4;
    private static final int EQUIPPED = 5;
    private static final int FAVORITES = 6;
    private static final int RECENT = 7;
    private static final int OUTFITS = 8;
    private final Map<Identifier, CosmeticPlacement> undo = new HashMap<>();
    private List<String> weaponTypes = List.of();
    private String weaponType = "";
    private Identifier jumpTarget;
    private boolean weaponPicker;
    private String outfitName = "";
    private String outfitStatus = "";
    private int listTop;
    private List<Entry> catalog = List.of();
    private Set<Identifier> islandEquipped = Set.of();
    private Map<Identifier, Entry> evolvedByBase = Map.of();
    private final Set<Identifier> expandedSkins = new HashSet<>();
    private List<Entry> matches = List.of();
    private List<Entry> visible = List.of();
    private List<ItemStack> icons = List.of();
    private String query = "";
    private boolean filterChanged;
    private int filterDelay;
    private AvatarRenderState avatarState;
    private int avatarTick = Integer.MIN_VALUE;
    private String inspectedStatus = "";
    private int resourceRevision;
    private EditBox searchBox;
    private Entry inspected;
    private Entry triedWeapon;
    private final Set<String> hiddenSlots = new HashSet<>();
    private record SlotIcon(int x, int y, ItemStack item) {}
    private final List<SlotIcon> slotIcons = new ArrayList<>();
    private int category;
    private int page;
    private int rows;
    private int left;
    private int previewWidth;
    private int listX;
    private int listWidth;
    private int previewBottom;
    private int figureSize;
    private float avatarYaw = 158;
    private boolean rotating;
    private double dragDistance;
    private ItemStack previewStack = ItemStack.EMPTY;
    private boolean adjusting;
    private boolean previewCrouching;

    private boolean rearView() {
        return Math.abs(avatarYaw) < 90;
    }

    private boolean equipped(Entry entry) {
        return Wardrobe.selected(entry.slot, entry.id);
    }

    WardrobeScreen() {
        super(Component.literal("Island Wardrobe"));
        var view = Wardrobe.preferences.view;
        category = Math.clamp(view.category(), 0, CATEGORIES.size() - 1);
        query = view.query();
        page = view.page();
        avatarYaw = view.yaw();
        weaponType = view.weapon();
    }

    @Override
    protected void init() {
        resourceRevision = Wardrobe.resourceRevision;
        listWidth = Math.min(305, width * 35 / 100);
        listX = width - Math.max(12, width / 23) - listWidth;
        previewWidth = width * 44 / 100;
        left = Math.max(0, width * 36 / 100 - (previewWidth + 4) / 2);
        if (cachedCatalog == null || cachedCatalog.resources() != resourceRevision) {
            cachedCatalog = loadCatalog();
        }
        catalog = cachedCatalog.entries();
        islandEquipped = findIslandEquipped();
        evolvedByBase = cachedCatalog.evolutions();
        weaponTypes = cachedCatalog.weaponTypes();
        expandedSkins.retainAll(evolvedByBase.keySet());
        evolvedByBase.forEach((base, evolved) -> {
            if (equipped(evolved) || islandEquipped.contains(evolved.id)) expandedSkins.add(base);
        });
        if (!weaponTypes.contains(weaponType)) weaponType = "";
        if (triedWeapon != null && !catalog.contains(triedWeapon)) triedWeapon = null;
        if (inspected != null) {
            if (catalog.contains(inspected)) updatePreviewAsset();
            else clearInspection();
        }
        layout();
    }

    private Catalog loadCatalog() {
        var resources = minecraft.getResourceManager();
        var entries = resources.listResources("items/island_cosmetics",
                id -> id.getPath().endsWith(".json") && Wardrobe.catalogModel(Wardrobe.itemModelId(id)))
                .keySet().stream().map(resource -> {
                    var id = Wardrobe.itemModelId(resource);
                    String slot = Wardrobe.slot(id.getPath());
                    if (POSE_SUFFIX.matcher(id.getPath()).find() || !Wardrobe.canEquip(id, slot)) return null;
                    if ("back".equals(slot) && !id.equals(Wardrobe.backWearableModel(resources, id))) return null;
                    return Entry.from(id);
                }).filter(Objects::nonNull)
                .sorted(Comparator.comparing(Entry::category).thenComparing(Entry::slot)
                        .thenComparing(Entry::name).thenComparing(Entry::variant)).toList();
        var ids = new HashSet<Identifier>();
        for (var entry : entries) ids.add(entry.id);
        var evolutions = new HashMap<Identifier, Entry>();
        for (var entry : entries) {
            if (ids.contains(entry.base)) evolutions.put(entry.base, entry);
        }
        var types = entries.stream().filter(entry -> entry.category.equals("Weapons"))
                .map(Entry::slot).distinct().sorted().toList();
        return new Catalog(resourceRevision, entries, Map.copyOf(evolutions), types);
    }

    private void layout() {
        avatarState = null;
        inspectedStatus = inspected == null ? "" : cosmeticStatus(inspected);
        previewBottom = Math.min(height - (adjusting ? 137 : 87), height * 77 / 100);
        listTop = category == WEAPONS ? 147 : 124;
        rows = Math.max(1, (height - listTop - 27) / 24);
        figureSize = Math.max(12, Math.min(previewWidth * 34 / 100,
                Math.min(height * 22 / 100, (previewBottom - 16) / 2)));
        boolean searchFocused = searchBox == null || getFocused() == searchBox;
        int cursor = searchBox == null ? query.length() : searchBox.getCursorPosition();
        clearWidgets();
        String filter = WeaponSkinNames.searchText(query);
        String[] terms = filter.isEmpty() ? new String[0] : filter.split(" ");
        var recentIds = Wardrobe.preferences.recent();
        matches = category == OUTFITS ? List.of() : catalog.stream()
                .filter(entry -> matchesCategory(entry, recentIds)
                        && WeaponSkinNames.matches(entry.search(), terms))
                .toList();
        if (category == RECENT) {
            matches = matches.stream().sorted(Comparator.comparingInt(entry -> recentIds.indexOf(entry.id.toString())))
                    .toList();
        } else if (category != OUTFITS) {
            var results = new HashSet<>(matches);
            boolean groupedVariants = category == 0 || category == WEAPONS;
            matches = matches.stream().sorted(Comparator.comparingInt(entry -> {
                int rank = equippedRank(entry);
                var evolved = groupedVariants ? evolvedByBase.get(entry.id) : null;
                return evolved != null && results.contains(evolved) ? Math.min(rank, equippedRank(evolved)) : rank;
            })).toList();
        }
        if (category == 0 || category == WEAPONS) {
            var filtered = new HashSet<>(matches);
            var filteredIds = new HashSet<Identifier>();
            for (var entry : matches) filteredIds.add(entry.id);
            var grouped = new ArrayList<Entry>(matches.size());
            for (var entry : matches) {
                var base = entry.base;
                if (base != null && evolvedByBase.containsKey(base)
                        && filteredIds.contains(base)) continue;
                grouped.add(entry);
                var evolved = evolvedByBase.get(entry.id);
                if (evolved != null && filtered.contains(evolved) && expandedSkins.contains(entry.id)) {
                    grouped.add(evolved);
                }
            }
            matches = List.copyOf(grouped);
        }
        var outfitNames = category == OUTFITS ? Wardrobe.preferences.outfitNames() : List.<String>of();
        int pages = pageCount(category == OUTFITS ? outfitNames.size() : matches.size());
        page = Math.clamp(page, 0, pages - 1);
        if (jumpTarget != null) {
            for (int i = 0; i < matches.size(); i++) {
                if (matches.get(i).id.equals(jumpTarget)) {
                    page = i / rows;
                    break;
                }
            }
            jumpTarget = null;
        }
        visible = matches.stream().skip((long) page * rows).limit(rows).toList();
        icons = visible.stream().map(entry -> Wardrobe.preview(entry.id)).toList();
        int tabWidth = listWidth / 3;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            int tab = i;
            addRenderableWidget(new Tile(CATEGORIES.get(i), listX + i % 3 * tabWidth,
                    37 + i / 3 * 20, tabWidth - 2, 18, i == category, false, ignored -> {
                if (category != tab) clearInspection();
                category = tab;
                page = 0;
                weaponPicker = false;
                if (tab != OUTFITS) outfitStatus = "";
                layout();
            }));
        }

        searchBox = null;
        if (category == OUTFITS) {
            addOutfitRows(outfitNames);
        } else {
            addSearchAndFilters(searchFocused, cursor);
            if (weaponPicker && category == WEAPONS) addWeaponPicker();
            for (int row = 0; !weaponPicker && row < visible.size(); row++) {
                Entry entry = visible.get(row);
                String label = (entry.category.equals("Weapons") && weaponType.isEmpty()
                        ? titleCase(entry.slot) + "  " : "") + entry.label();
                boolean group = (category == 0 || category == WEAPONS) && evolvedByBase.containsKey(entry.id);
                if (group && !expandedSkins.contains(entry.id) && equippedRank(evolvedByBase.get(entry.id)) < 2) {
                    label += "  (Evolved equipped)";
                }
                String badges = equipped(entry) ? "  ✓" : islandEquipped.contains(entry.id) ? "  Island" : "";
                if (Wardrobe.preferences.favorite(entry.id.toString())) badges += "  ★";
                int rowWidth = listWidth - (group ? 23 : 0);
                int nameWidth = Math.max(0, rowWidth - 31 - font.width(badges));
                String shown = font.width(label) <= nameWidth ? label
                        : font.plainSubstrByWidth(label, Math.max(0, nameWidth - font.width("…"))) + "…";
                int rowY = listTop + row * 24;
                var tile = addRenderableWidget(new Tile(shown + badges, listX, rowY, rowWidth, 22,
                        entry.equals(inspected), true, ignored -> inspect(entry, true)));
                if (!shown.equals(label)) tile.setTooltip(Tooltip.create(Component.literal(label + badges)));
                if (group) {
                    boolean open = expandedSkins.contains(entry.id);
                    var arrow = addRenderableWidget(new Tile(open ? "▴" : "▾", listX + listWidth - 22,
                            rowY, 22, 22, open, false, ignored -> {
                        if (!expandedSkins.remove(entry.id)) expandedSkins.add(entry.id);
                        layout();
                    }));
                    arrow.setTooltip(Tooltip.create(Component.literal(open ? "Hide evolved skin" : "Show evolved skin")));
                }
            }
        }

        if (inspected != null) {
            Entry entry = inspected;
            int actionWidth = (cardWidth() - 20) / 2;
            boolean chroma = entry.category.equals("Weapons");
            int primaryWidth = chroma ? (cardWidth() - 24) / 3 : actionWidth;
            addRenderableWidget(new ActionTile(equipped(entry) ? "Unequip" : "Equip", cardLeft() + 8, previewBottom + 42,
                    primaryWidth, 17, true, ignored -> {
                Wardrobe.rememberLook();
                if (equipped(entry)) {
                    Wardrobe.choices.remove(entry.slot);
                    if (entry.equals(triedWeapon)) triedWeapon = null;
                    clearInspection();
                } else {
                    Wardrobe.choices.setProperty(entry.slot, entry.id.toString());
                    if (entry.base != null) expandedSkins.add(entry.base);
                    page = 0;
                }
                Wardrobe.save();
                Wardrobe.refreshSelections(minecraft);
                layout();
            }));
            addRenderableWidget(new ActionTile(adjusting ? "Done" : "Adjust", cardLeft() + 12 + primaryWidth,
                    previewBottom + 42, primaryWidth, 17, adjusting, ignored -> {
                if (adjusting) Wardrobe.savePlacement();
                adjusting = !adjusting;
                layout();
            })).setTooltip(Tooltip.create(Component.literal("Use the sliders to move or resize. Drag the player to rotate.")));
            if (chroma) {
                addRenderableWidget(new ActionTile("Chroma", cardLeft() + 16 + primaryWidth * 2,
                        previewBottom + 42, primaryWidth, 17, false,
                        ignored -> minecraft.setScreen(new ChromaScreen(this, entry.id))));
            }
            if (adjusting) addPlacementControls(entry, actionWidth);
            boolean favorite = Wardrobe.preferences.favorite(entry.id.toString());
            addRenderableWidget(new Tile(favorite ? "★" : "☆", cardLeft() + cardWidth() - 37, previewBottom + 8,
                    15, 14, favorite, false, ignored -> {
                Wardrobe.preferences.toggleFavorite(entry.id.toString());
                Wardrobe.save();
                layout();
            })).setTooltip(Tooltip.create(Component.literal(favorite ? "Remove favorite" : "Add favorite")));
            addRenderableWidget(new Tile("×", cardLeft() + cardWidth() - 20, previewBottom + 8,
                    15, 14, false, false, ignored -> {
                if (entry.equals(triedWeapon)) triedWeapon = null;
                clearInspection();
                layout();
            }));
        }

        int controlsX = Math.max(12, width * 8 / 100);
        int controlsY = Math.max(18, height * 8 / 100);
        var toggle = addRenderableWidget(new Tile(Wardrobe.preferences.overrides ? "Local looks on" : "Local looks off",
                controlsX, controlsY, 96, 16, false, false, ignored -> {
            Wardrobe.toggleOverrides();
            layout();
        }));
        toggle.setTooltip(Tooltip.create(Component.literal("Switch between your local and Island looks")));
        addRenderableWidget(new Tile("Kill effects", controlsX, controlsY + 18,
                96, 16, false, false, ignored -> {
            Wardrobe.savePlacement();
            var skin = inspected != null && inspected.category.equals("Weapons") ? inspected.id
                    : triedWeapon != null ? triedWeapon.id : null;
            minecraft.setScreen(new KillEffectsScreen(this, skin));
        }));
        addRenderableWidget(new Tile("Weapon loadouts", controlsX,
                controlsY + 36, 96, 16, false, false, ignored -> minecraft.setScreen(new WeaponLoadoutsScreen(this, weaponTypes))));
        addPreviewSlots();
        addRenderableWidget(new Tile("Shared looks", controlsX, controlsY + 72, 96, 16,
                Wardrobe.preferences.shareLooks, false, ignored -> minecraft.setScreen(new SharingScreen(this))));
        addRenderableWidget(new Tile("Reset preview", controlsX,
                controlsY + 54, 96, 16, false, false, ignored -> {
            clearInspection();
            triedWeapon = null;
            hiddenSlots.clear();
            avatarYaw = 158;
            layout();
        }));
        var undoLook = addRenderableWidget(new Tile("Undo last change", controlsX, controlsY + 90, 96, 16,
                false, false, ignored -> {
            clearInspection();
            triedWeapon = null;
            Wardrobe.undoLook(minecraft);
            layout();
        }));
        undoLook.active = Wardrobe.canUndoLook();
        int footer = height - 26;
        addRenderableWidget(new Tile("‹", listX, footer, 24, 18, false, false, ignored -> { page--; layout(); })).visible = !weaponPicker && page > 0;
        addRenderableWidget(new Tile("›", listX + listWidth - 24, footer, 24, 18, false, false, ignored -> { page++; layout(); })).visible = !weaponPicker && page + 1 < pages;
    }

    static String cosmeticLabel(Identifier id, String slot) {
        return id.getPath().startsWith(Wardrobe.PREFIX + "weapon_skins/")
                && Wardrobe.slot(id.getPath()).equals(slot) ? Entry.from(id).label() : "Unknown skin";
    }

    void showWeapon(Identifier id) {
        var client = Minecraft.getInstance();
        client.setScreen(this);
        category = WEAPONS;
        weaponType = Wardrobe.slot(id.getPath());
        weaponPicker = false;
        query = "";
        page = 0;
        inspect(Entry.from(id), true);
    }

    void clearWeaponPreview(String slot) {
        if (triedWeapon != null && triedWeapon.slot.equals(slot)) triedWeapon = null;
        if (inspected != null && inspected.slot.equals(slot)) clearInspection();
    }

    private int pageCount(int items) {
        return Math.max(1, (items + rows - 1) / rows);
    }

    private int equippedRank(Entry entry) {
        if (equipped(entry)) return 0;
        return islandEquipped.contains(entry.id) ? 1 : 2;
    }

    private Set<Identifier> findIslandEquipped() {
        var player = minecraft.player;
        if (player == null) return Set.of();
        var found = new HashSet<Identifier>();
        addIslandLook(found, player.getItemBySlot(EquipmentSlot.HEAD));
        addIslandLook(found, player.getMainHandItem());
        addIslandLook(found, player.getOffhandItem());
        for (var entity : player.getIndirectPassengers()) {
            if (entity instanceof net.minecraft.world.entity.Display.ItemDisplay display) {
                var visual = display.itemRenderState();
                if (visual != null) addIslandLook(found, visual.itemStack());
            } else if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand stand) {
                for (var slot : EquipmentSlot.values()) addIslandLook(found, stand.getItemBySlot(slot));
            }
        }
        return found;
    }

    private void addIslandLook(Set<Identifier> found, ItemStack stack) {
        String slot = Wardrobe.cosmeticSlot(stack);
        if (slot.isEmpty()) return;
        var id = stack.get(DataComponents.ITEM_MODEL);
        if (id == null || !Wardrobe.canEquip(id, slot)) return;
        var base = id.withPath(path -> POSE_SUFFIX.matcher(path).replaceFirst(""));
        if (slot.equals("back")) base = Wardrobe.backWearableModel(minecraft.getResourceManager(), base);
        found.add(base);
    }

    private boolean matchesCategory(Entry entry, List<String> recent) {
        return switch (category) {
            case 0 -> true;
            case EQUIPPED -> equippedRank(entry) < 2;
            case FAVORITES -> Wardrobe.preferences.favorite(entry.id.toString());
            case RECENT -> recent.contains(entry.id.toString());
            case WEAPONS -> entry.category.equals("Weapons")
                    && (weaponType.isEmpty() || weaponType.equals(entry.slot));
            default -> entry.category.equals(CATEGORIES.get(category));
        };
    }

    private void addSearchAndFilters(boolean searchFocused, int cursor) {
        searchBox = new EditBox(font, listX, 100, listWidth - 22, 19, Component.literal("Search cosmetics"));
        searchBox.setHint(Component.literal("Search cosmetics"));
        searchBox.setValue(query);
        searchBox.setResponder(value -> {
            query = value;
            page = 0;
            filterChanged = true;
            filterDelay = 2;
        });
        addRenderableWidget(searchBox);
        var clear = addRenderableWidget(new Tile("×", listX + listWidth - 20, 100,
                20, 19, false, false, ignored -> {
            searchBox.setValue("");
            setFocused(searchBox);
            searchBox.setFocused(true);
        }));
        clear.active = !query.isEmpty();
        clear.setTooltip(Tooltip.create(Component.literal("Clear search")));
        if (searchFocused) {
            setFocused(searchBox);
            searchBox.setCursorPosition(Math.min(cursor, query.length()));
        }
        if (category != WEAPONS) return;
        String label = weaponType.isEmpty() ? "All weapon types" : titleCase(weaponType);
        int filterWidth = listWidth - 95;
        addRenderableWidget(new Tile(font.plainSubstrByWidth(label, Math.max(1, filterWidth - 13)) + " ▾",
                listX, 123, filterWidth, 19, weaponPicker, false, ignored -> {
            weaponPicker = !weaponPicker;
            layout();
        }));
        var player = minecraft.player;
        String held = player == null ? "" : Wardrobe.weapon(player.getMainHandItem());
        if (held.isEmpty() && player != null) held = Wardrobe.weapon(player.getOffhandItem());
        String heldSlot = held;
        var heldFilter = addRenderableWidget(new Tile("Held", listX + filterWidth + 2, 123, 31, 19,
                weaponType.equals(heldSlot) && !heldSlot.isEmpty(), false, ignored -> useWeaponFilter(heldSlot)));
        heldFilter.active = weaponTypes.contains(heldSlot);
        heldFilter.setTooltip(Tooltip.create(Component.literal("Show skins for your held weapon")));
        var current = Wardrobe.modelFor(heldSlot.isEmpty() ? weaponType : heldSlot);
        var equippedSkin = addRenderableWidget(new Tile("Skin", listX + filterWidth + 35, 123, 30, 19,
                false, false, ignored -> showWeapon(current)));
        equippedSkin.active = current != null;
        equippedSkin.setTooltip(Tooltip.create(Component.literal("Go to the equipped skin")));
        boolean pinned = !weaponType.isEmpty() && weaponType.equals(Wardrobe.preferences.pinnedWeapon);
        var pin = addRenderableWidget(new Tile(pinned ? "★" : "☆", listX + listWidth - 28, 123, 28, 19,
                pinned, false, ignored -> {
            Wardrobe.preferences.pinnedWeapon = pinned ? "" : weaponType;
            Wardrobe.save();
            layout();
        }));
        pin.active = !weaponType.isEmpty();
        pin.setTooltip(Tooltip.create(Component.literal(pinned ? "Unpin weapon type" : "Pin weapon type")));

    }

    private void addWeaponPicker() {
        int columnWidth = listWidth / 2;
        var pickerTypes = new ArrayList<>(weaponTypes);
        String pinned = Wardrobe.preferences.pinnedWeapon;
        if (pickerTypes.remove(pinned)) pickerTypes.addFirst(pinned);
        int count = pickerTypes.size() + 1;
        for (int i = 0; i < count; i++) {
            String type = i == 0 ? "" : pickerTypes.get(i - 1);
            String label = type.isEmpty() ? "All weapon types" : titleCase(type);
            label = font.plainSubstrByWidth(label, Math.max(0, columnWidth - 6));
            addRenderableWidget(new Tile(label, listX + i % 2 * columnWidth, listTop + i / 2 * 19,
                    columnWidth - 2, 18, weaponType.equals(type), false, ignored -> useWeaponFilter(type)));
        }
    }

    private void useWeaponFilter(String type) {
        weaponType = type;
        weaponPicker = false;
        page = 0;
        layout();
    }

    private void cycleWeapon(int direction) {
        int index = weaponType.isEmpty() ? 0 : weaponTypes.indexOf(weaponType) + 1;
        int next = Math.floorMod(index + direction, weaponTypes.size() + 1);
        weaponType = next == 0 ? "" : weaponTypes.get(next - 1);
        page = 0;
        layout();
    }

    private void addOutfitRows(List<String> names) {
        var nameBox = new EditBox(font, listX, 100, Math.max(24, listWidth - 48), 19,
                Component.literal("Outfit name"));
        nameBox.setHint(Component.literal("Outfit name"));
        nameBox.setMaxLength(32);
        nameBox.setValue(outfitName);
        nameBox.setResponder(value -> outfitName = value);
        addRenderableWidget(nameBox);
        addRenderableWidget(new Tile("Save", listX + listWidth - 44, 100, 44, 19, false, false, ignored -> {
            String name = outfitName.strip();
            if (Wardrobe.saveOutfit(name)) {
                outfitName = "";
                outfitStatus = "Saved " + name;
            } else {
                outfitStatus = name.isEmpty() ? "Name your outfit"
                        : Wardrobe.preferences.outfit(name) != null ? "That name is already used" : "Equip a cosmetic first";
            }
            layout();
        }));
        for (int row = 0; row < rows && page * rows + row < names.size(); row++) {
            String name = names.get(page * rows + row);
            addRenderableWidget(new Tile(name, listX, listTop + row * 24, listWidth, 22, false, false, ignored -> {
                clearInspection();
                triedWeapon = null;
                hiddenSlots.clear();
                Wardrobe.applyOutfit(minecraft, name);
                outfitStatus = "Loaded " + name;
                layout();
            }));
        }
    }

    private int catalogSize() {
        return category == OUTFITS ? Wardrobe.preferences.outfitNames().size() : matches.size();
    }

    private void inspect(Entry entry, boolean orient) {
        if (!entry.equals(inspected)) clearInspection();
        inspected = entry;
        if (orient && entry.category.equals("Weapons")) triedWeapon = entry;
        Wardrobe.preferences.opened(entry.id.toString());
        Wardrobe.savePlacement();
        updatePreviewAsset();
        if (orient && entry.slot.equals("back") && !rearView()) avatarYaw = 28;
        if (orient && !entry.slot.equals("back") && rearView()) avatarYaw = 158;
        layout();
    }

    private void clearInspection() {
        Wardrobe.savePlacement();
        adjusting = false;
        previewCrouching = false;
        inspected = null;
        previewStack = ItemStack.EMPTY;
    }

    private void addPreviewSlots() {
        slotIcons.clear();
        if (minecraft.player == null) return;
        int x = Math.max(4, width * 10 / 100 - 12);
        int y = Math.max(Math.max(18, height * 8 / 100) + 113, (height - 104) / 2);
        boolean compact = y + 103 > height;
        if (compact) y = Math.min(y, height - 51);
        addPreviewSlot("hat", "Hat", x, y, new ItemStack(Items.LEATHER_HELMET));
        addPreviewSlot("back", "Back", x + (compact ? 31 : 0), y + (compact ? 0 : 26), new ItemStack(Items.ELYTRA));
        addPreviewSlot("accessory", "Accessory", x, y + (compact ? 26 : 52), new ItemStack(Items.AMETHYST_SHARD));
        var held = minecraft.player.getMainHandItem();
        addPreviewSlot("weapon", "Weapon", x + (compact ? 31 : 0), y + (compact ? 26 : 78),
                Wardrobe.weapon(held).isEmpty() ? new ItemStack(Items.IRON_SWORD) : held);
    }

    private void addPreviewSlot(String slot, String label, int x, int y, ItemStack fallback) {
        var current = slot.equals("weapon") ? triedWeapon : inspected != null && inspected.slot.equals(slot) ? inspected : null;
        var id = current == null ? Wardrobe.modelFor(slot.equals("weapon") ? previewWeaponSlot() : slot) : current.id;
        if (id == null && !slot.equals("weapon")) id = attachedIslandModel(minecraft.player, slot);
        if (id == null) {
            var model = fallback.get(DataComponents.ITEM_MODEL);
            if (Wardrobe.cosmeticSlot(fallback).equals(slot)) id = model;
        }
        if (slot.equals("hat") && id == null) {
            var worn = minecraft.player.getItemBySlot(EquipmentSlot.HEAD);
            if (!worn.isEmpty()) fallback = worn;
            if (Wardrobe.cosmeticSlot(worn).equals("hat")) id = worn.get(DataComponents.ITEM_MODEL);
        }
        var target = id;
        boolean hidden = hiddenSlots.contains(slot);
        var tile = addRenderableWidget(new Tile("", x, y, 22, 23, false, false, ignored -> {
            if (target != null) revealEntry(target);
        }));
        tile.setTooltip(Tooltip.create(Component.literal(id == null ? label : Entry.from(id).label())));
        slotIcons.add(new SlotIcon(x + 3, y + 4, id == null ? fallback : Wardrobe.preview(id)));
        var eye = addRenderableWidget(new Button(x + 16, y - 2, 12, 10,
                Component.literal((hidden ? "Show " : "Hide ") + label), ignored -> {
                    if (!hiddenSlots.remove(slot)) hiddenSlots.add(slot);
                    layout();
                }, narration -> narration.get()) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                int left = getX(), top = getY();
                int color = isHoveredOrFocused() ? 0xFFFFFFFF : hidden ? 0xFF999999 : 0xFFDADADA;
                graphics.fill(left, top, left + 12, top + 10, 0xF01C222A);
                graphics.fill(left + 3, top + 2, left + 9, top + 3, color);
                graphics.fill(left + 2, top + 3, left + 3, top + 7, color);
                graphics.fill(left + 9, top + 3, left + 10, top + 7, color);
                graphics.fill(left + 3, top + 7, left + 9, top + 8, color);
                graphics.fill(left + 5, top + 4, left + 7, top + 6, color);
                if (hidden) {
                    for (int i = 0; i < 8; i++) {
                        int slashX = left + 2 + i;
                        int slashY = top + 8 - i;
                        graphics.fill(slashX, slashY, slashX + 1, slashY + 1, 0xFFFFCE83);
                    }
                }
            }
        });
        eye.setTooltip(Tooltip.create(eye.getMessage()));
    }

    private void revealEntry(Identifier id) {
        var entry = catalog.stream().filter(candidate -> candidate.id.equals(id)).findFirst().orElse(null);
        if (entry == null) {
            boolean back = Wardrobe.slot(id.getPath()).equals("back");
            var base = back ? Wardrobe.backWearableModel(minecraft.getResourceManager(), id) : id;
            var normalized = base.withPath(path -> POSE_SUFFIX.matcher(path).replaceFirst(""));
            entry = catalog.stream().filter(candidate -> candidate.id.equals(normalized)).findFirst().orElse(null);
        }
        if (entry == null) return;
        category = CATEGORIES.indexOf(entry.category);
        weaponPicker = false;
        weaponType = entry.category.equals("Weapons") ? entry.slot : "";
        query = "";
        page = 0;
        if (entry.base != null) expandedSkins.add(entry.base);
        jumpTarget = entry.id;
        inspect(entry, true);
    }

    private void updatePreviewAsset() {
        previewStack = Wardrobe.poseVariant(minecraft, inspected.id, inspected.slot, previewCrouching);
    }

    private void addPlacementControls(Entry entry, int columnWidth) {
        for (Axis axis : Axis.values()) {
            int x = cardLeft() + 8 + (axis.ordinal() % 2) * (columnWidth + 4);
            int y = previewBottom + 63 + (axis.ordinal() / 2) * 18;
            addRenderableWidget(new PlacementSlider(entry.id, axis, x, y, columnWidth));
        }
        int y = previewBottom + 102;
        int buttonWidth = (cardWidth() - 24) / 3;
        addRenderableWidget(new Tile("Reset", cardLeft() + 8, y, buttonWidth, 16, false, false, ignored -> {
            changePlacement(entry.id, CosmeticPlacement.defaultFor(entry.id));
            layout();
        }));
        addRenderableWidget(new Tile("Undo", cardLeft() + 12 + buttonWidth, y, buttonWidth, 16, false, false,
                ignored -> undoPlacement()));
        addRenderableWidget(new Tile(previewCrouching ? "Stand" : "Sneak", cardLeft() + 16 + buttonWidth * 2,
                y, buttonWidth, 16, false, false, ignored -> {
            previewCrouching = !previewCrouching;
            updatePreviewAsset();
            layout();
        }));
    }

    private void changePlacement(Identifier id, CosmeticPlacement next) {
        var previous = Wardrobe.placement(id);
        if (previous.equals(next)) return;
        undo.put(id, previous);
        Wardrobe.setPlacement(id, next);
        Wardrobe.savePlacement();
    }

    private void undoPlacement() {
        if (inspected == null) return;
        var previous = undo.remove(inspected.id);
        if (previous == null) return;
        Wardrobe.setPlacement(inspected.id, previous);
        Wardrobe.savePlacement();
        layout();
    }

    private enum Axis {
        SIDE("Side"), HEIGHT("Height"), DEPTH("Depth"), SCALE("Size");

        private final String label;

        Axis(String label) {
            this.label = label;
        }

        double fraction(CosmeticPlacement p) {
            float v = switch (this) {
                case SIDE -> p.side();
                case HEIGHT -> p.height();
                case DEPTH -> p.depth();
                case SCALE -> p.scale();
            };
            return (v - min()) / (max() - min());
        }

        CosmeticPlacement placed(CosmeticPlacement p, double fraction) {
            float v = Math.round((min() + fraction * (max() - min())) * 100) / 100F;
            return switch (this) {
                case SIDE -> new CosmeticPlacement(v, p.height(), p.depth(), p.scale());
                case HEIGHT -> new CosmeticPlacement(p.side(), v, p.depth(), p.scale());
                case DEPTH -> new CosmeticPlacement(p.side(), p.height(), v, p.scale());
                case SCALE -> new CosmeticPlacement(p.side(), p.height(), p.depth(), v);
            };
        }

        private float min() {
            return this == SCALE ? CosmeticPlacement.MIN_SCALE : CosmeticPlacement.MIN_OFFSET;
        }

        private float max() {
            return this == SCALE ? CosmeticPlacement.MAX_SCALE : CosmeticPlacement.MAX_OFFSET;
        }
    }

    private final class PlacementSlider extends AbstractSliderButton {
        private final Identifier model;
        private final Axis axis;
        private CosmeticPlacement beforeDrag;

        PlacementSlider(Identifier model, Axis axis, int x, int y, int width) {
            super(x, y, width, 16, Component.literal(axis.label), axis.fraction(Wardrobe.placement(model)));
            this.model = model;
            this.axis = axis;
            updateMessage();
        }

        @Override
        protected void applyValue() {
            var previous = Wardrobe.placement(model);
            if (beforeDrag == null) undo.put(model, previous);
            Wardrobe.setPlacement(model, axis.placed(previous, value));
        }

        @Override
        protected void updateMessage() {
            var placement = Wardrobe.placement(model);
            String amount = switch (axis) {
                case SIDE -> signedOffset(placement.side());
                case HEIGHT -> signedOffset(placement.height());
                case DEPTH -> signedOffset(placement.depth());
                case SCALE -> Math.round(placement.scale() * 100) + "%";
            };
            setMessage(Component.literal(axis.label + " " + amount));
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (event.key() != GLFW.GLFW_KEY_LEFT && event.key() != GLFW.GLFW_KEY_RIGHT) {
                return super.keyPressed(event);
            }
            if (!canChangeValue) return super.keyPressed(event);
            double amount = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0 ? 0.05 : 0.01;
            double direction = event.key() == GLFW.GLFW_KEY_RIGHT ? 1 : -1;
            setValue(value + direction * amount / (axis.max() - axis.min()));
            return true;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            beforeDrag = Wardrobe.placement(model);
            super.onClick(event, doubleClick);
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            super.onRelease(event);
            if (beforeDrag != null && !beforeDrag.equals(Wardrobe.placement(model))) undo.put(model, beforeDrag);
            beforeDrag = null;
            Wardrobe.savePlacement();
        }

        @Override
        public void setFocused(boolean focused) {
            super.setFocused(focused);
            if (!focused) Wardrobe.savePlacement();
        }

        private String signedOffset(float value) {
            return String.format(Locale.ROOT, "%+.2f", value);
        }
    }

    private String previewWeaponSlot() {
        if (triedWeapon != null) return triedWeapon.slot;
        if (minecraft.player == null) return "";
        return Wardrobe.weapon(minecraft.player.getMainHandItem());
    }

    private final class ActionTile extends Button {
        private final boolean primary;

        ActionTile(String label, int x, int y, int width, int height, boolean primary, OnPress action) {
            super(x, y, width, height, Component.literal(label), action, DEFAULT_NARRATION);
            this.primary = primary;
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean hover = isHoveredOrFocused();
            int face = primary ? (hover ? 0xFFFFAB30 : 0xFFF58B19) : (hover ? 0xFF20B9E9 : 0xFF007EBA);
            int light = primary ? 0xFFFFD374 : 0xFF73E1FF;
            int shade = primary ? 0xFF9B420E : 0xFF003E69;
            graphics.fill(x + 1, y, x + w - 1, y + h, 0xFF101D30);
            graphics.fill(x, y + 2, x + w, y + h - 2, 0xFF101D30);
            graphics.fill(x + 1, y + 1, x + w - 1, y + h - 3, face);
            graphics.fill(x + 2, y + 1, x + w - 2, y + 2, light);
            graphics.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, shade);
            String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(1, w - 5));
            graphics.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 10) / 2,
                    primary ? 0xFF291509 : 0xFFFFFFFF, !primary);
        }
    }

    private final class Tile extends Button {
        private final boolean selected;
        private final boolean listRow;

        Tile(String label, int x, int y, int width, int height, boolean selected, boolean listRow, OnPress action) {
            super(x, y, width, height, Component.literal(label), action, DEFAULT_NARRATION);
            this.selected = selected;
            this.listRow = listRow;
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean highlight = isHoveredOrFocused();
            if (selected || highlight) {
                graphics.fill(x, y, x + w, y + h, selected ? 0xC0374964 : 0x4938495C);
            }
            if (listRow) {
                graphics.drawString(font, getMessage(), x + 27, y + (h - 8) / 2, 0xFFF1F1F1);
            } else {
                graphics.drawCenteredString(font, getMessage(), x + w / 2, y + (h - 8) / 2,
                        selected ? 0xFFFFFFFF : 0xFFD1D1D1);
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x9C000000);
        int pages = pageCount(catalogSize());
        if (pages > 1 && !weaponPicker) {
            graphics.drawCenteredString(font, "Page " + (page + 1) + " of " + pages,
                    listX + listWidth / 2, height - 20, 0xFFBCBCBC);
        }
        if (category == OUTFITS) {
            if (!outfitStatus.isEmpty() || catalogSize() == 0) {
                String status = outfitStatus.isEmpty() ? "No saved outfits" : outfitStatus;
                graphics.drawCenteredString(font, font.plainSubstrByWidth(status, listWidth),
                        listX + listWidth / 2, height - 39, 0xFFD2D2D2);
            }
        } else if (!weaponPicker && (catalog.isEmpty() || matches.isEmpty())) {
            String message = catalog.isEmpty() ? "Load the Island resource pack" : "No matching cosmetics";
            graphics.drawCenteredString(font, message, listX + listWidth / 2, listTop + 7, 0xFFD2D2D2);
        }

        renderPlayer(graphics);
        graphics.nextStratum();
        renderDetails(graphics);
        for (var icon : slotIcons) graphics.renderItem(icon.item(), icon.x(), icon.y());
        graphics.nextStratum();
        super.render(graphics, mouseX, mouseY, delta);
        for (int row = 0; !weaponPicker && row < icons.size(); row++) {
            graphics.renderItem(icons.get(row), listX + 5, listTop + 3 + row * 24);
        }
    }

    private void renderPlayer(GuiGraphics graphics) {
        var player = minecraft.player;
        if (player == null) return;
        if (avatarState == null || avatarTick != player.tickCount) {
            avatarState = extractAvatar(player);
            avatarTick = player.tickCount;
        }
        var state = avatarState;
        if (state == null) return;
        state.bodyRot = avatarYaw;
        int centerX = left + (previewWidth + 4) / 2;
        int centerY = previewBottom - figureSize - 4;
        int halfWidth = Math.max(1, Math.min(centerX, listX - 8 - centerX));
        int halfHeight = Math.max(1, Math.min(centerY, height - centerY));
        graphics.submitEntityRenderState(state, figureSize, AVATAR_TRANSLATION,
                AVATAR_ROTATION, AVATAR_CAMERA, centerX - halfWidth, centerY - halfHeight,
                centerX + halfWidth, centerY + halfHeight);
    }

    private AvatarRenderState extractAvatar(net.minecraft.client.player.LocalPlayer player) {
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(player);
        var entityState = renderer.createRenderState(player, 1.0F);
        if (!(entityState instanceof AvatarRenderState state)) return null;
        state.yRot = 0;
        state.xRot = 0;
        state.lightCoords = 0xF000F0;
        state.shadowPieces.clear();
        state.nameTag = null;
        state.nameTagAttachment = null;
        state.outlineColor = 0;
        boolean poseChanged = state.isCrouching != previewCrouching;
        state.pose = previewCrouching ? Pose.CROUCHING : Pose.STANDING;
        state.isCrouching = previewCrouching;
        if (poseChanged && Wardrobe.active) {
            previewEquippedPose(player, state, "back", previewCrouching ? Wardrobe.crouchingBack : Wardrobe.back);
            previewEquippedPose(player, state, "hat", previewCrouching ? Wardrobe.crouchingHat : Wardrobe.hat);
            previewEquippedPose(player, state, "accessory", previewCrouching ? Wardrobe.crouchingAccessory : Wardrobe.accessory);
        }
        if (inspected != null && !previewStack.isEmpty()) {
            Wardrobe.previewCosmetic(player, state, inspected.slot, previewStack, inspected.id);
        }
        if (triedWeapon != null && !hiddenSlots.contains("weapon")) {
            Wardrobe.previewHeldWeapon(player, state, triedWeapon.slot, triedWeapon.id);
        }
        if (hiddenSlots.contains("hat")) {
            state.headItem.clear();
            state.wornHeadType = null;
            state.wornHeadProfile = null;
        }
        if (hiddenSlots.contains("back")) {
            var back = ((BackRenderState) state).wardrobeBack();
            if (back != null) back.clear();
            state.showCape = false;
        }
        boolean mainRight = state.mainArm == HumanoidArm.RIGHT;
        boolean weaponOffhand = previewWeaponSlot().equals(Wardrobe.weapon(player.getOffhandItem()))
                && !previewWeaponSlot().isEmpty() && !previewWeaponSlot().equals(Wardrobe.weapon(player.getMainHandItem()));
        if (hiddenSlots.contains("weapon")) {
            (mainRight != weaponOffhand ? state.rightHandItemState : state.leftHandItemState).clear();
        }
        if (hiddenSlots.contains("accessory") && !weaponOffhand) {
            (mainRight ? state.leftHandItemState : state.rightHandItemState).clear();
        }
        return state;
    }

    private void previewEquippedPose(net.minecraft.client.player.LocalPlayer player, AvatarRenderState state,
                                      String slot, ItemStack stack) {
        if (!stack.isEmpty() && (inspected == null || !slot.equals(inspected.slot))) {
            Wardrobe.previewCosmetic(player, state, slot, stack, Wardrobe.modelFor(slot));
        }
    }

    private int cardWidth() {
        return Math.min(190, previewWidth - 16);
    }

    private int cardLeft() {
        return left + (previewWidth + 4 - cardWidth()) / 2;
    }

    private void renderDetails(GuiGraphics graphics) {
        if (inspected == null) return;
        int x = cardLeft();
        int y = previewBottom + 5;
        int w = cardWidth();
        int bottom = y + (adjusting ? 118 : 61);
        graphics.fill(x + 1, y, x + w - 1, bottom, 0xFF0E1C31);
        graphics.fill(x, y + 2, x + w, bottom - 2, 0xFF0E1C31);
        graphics.fill(x + 1, y + 2, x + w - 1, bottom - 2, 0xFF233F65);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 18, 0xFF007EAE);
        graphics.fill(x + 2, y + 1, x + w - 2, y + 2, 0xFF60D9F6);
        graphics.fill(x + 1, y + 17, x + w - 1, y + 18, 0xFF004D75);
        graphics.drawString(font, font.plainSubstrByWidth(inspected.label(), w - 46), x + 8, y + 7, 0xFFF6F6F6);
        String description = inspected.category.equals("Weapons") ? titleCase(inspected.slot) + " skin" :
                switch (inspected.slot) {
                    case "back" -> "Worn on your back";
                    case "hat" -> "Worn on your head";
                    default -> "Held in your off hand";
                };
        graphics.drawString(font, description, x + 8, y + 18, 0xFFBDBDBD);
        graphics.drawString(font, font.plainSubstrByWidth(inspectedStatus, w - 16), x + 8, y + 29, 0xFFDCE5F0);
    }

    private String cosmeticStatus(Entry entry) {
        var player = minecraft.player;
        if (player == null) return "";
        if (entry.slot.equals("accessory") && !Wardrobe.canReplaceAccessory(player.getOffhandItem())) {
            return "Blocked by your off-hand item";
        }
        ItemStack original = switch (entry.slot) {
            case "hat" -> player.getItemBySlot(EquipmentSlot.HEAD);
            case "accessory" -> player.getOffhandItem();
            case "back" -> ItemStack.EMPTY;
            default -> entry.slot.equals(Wardrobe.weapon(player.getOffhandItem()))
                    ? player.getOffhandItem() : player.getMainHandItem();
        };
        if (entry.slot.equals("hat") && !original.isEmpty() && !Wardrobe.cosmeticSlot(original).equals("hat")) {
            return "Blocked by your helmet";
        }
        var island = original.get(DataComponents.ITEM_MODEL);
        if (!Wardrobe.cosmeticSlot(original).equals(entry.slot)) island = null;
        if (island == null) island = attachedIslandModel(player, entry.slot);
        String origin = island == null ? "" : Entry.from(island).label();
        if (equipped(entry)) {
            if (!Wardrobe.preferences.overrides) return "Local look paused";
            if (Wardrobe.modelFor(entry.slot) == null) return "Waiting for model resources";
            if (entry.category.equals("Weapons") && !Wardrobe.weapon(original).equals(entry.slot)) {
                return "Equip a matching weapon to see it";
            }
            return origin.isEmpty() ? "Equipped locally" : "Local replaces " + origin;
        }
        return origin.isEmpty() ? "Preview" : "Island equipped: " + origin;
    }

    private Identifier attachedIslandModel(net.minecraft.world.entity.Entity player, String slot) {
        for (var entity : player.getIndirectPassengers()) {
            if (entity instanceof net.minecraft.world.entity.Display.ItemDisplay display) {
                var visual = display.itemRenderState();
                if (visual != null && Wardrobe.cosmeticSlot(visual.itemStack()).equals(slot)) {
                    return visual.itemStack().get(DataComponents.ITEM_MODEL);
                }
            } else if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand stand) {
                for (var equipment : EquipmentSlot.values()) {
                    ItemStack stack = stand.getItemBySlot(equipment);
                    if (Wardrobe.cosmeticSlot(stack).equals(slot)) return stack.get(DataComponents.ITEM_MODEL);
                }
            }
        }
        return null;
    }

    static String titleCase(String value) {
        var words = value.replace('_', ' ').split(" ");
        var label = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!label.isEmpty()) label.append(' ');
            label.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return label.toString();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical == 0) return super.mouseScrolled(x, y, horizontal, vertical);
        if (x < listX || x >= listX + listWidth || y >= height - 26) {
            return super.mouseScrolled(x, y, horizontal, vertical);
        }
        if (category == WEAPONS && y >= 123 && (y < listTop || weaponPicker)) {
            cycleWeapon(vertical < 0 ? 1 : -1);
            return true;
        }
        if (y < listTop) return super.mouseScrolled(x, y, horizontal, vertical);
        int lastPage = pageCount(catalogSize()) - 1;
        int nextPage = Math.clamp(page + (vertical < 0 ? 1 : -1), 0, lastPage);
        if (page != nextPage) {
            page = nextPage;
            layout();
        }
        return true;
    }

    private boolean insideAvatar(double x, double y) {
        return x >= left + 7 && x < left + previewWidth - 3
                && y >= Math.max(0, previewBottom - figureSize * 2 - 6) && y < previewBottom;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT || minecraft.player == null
                || !insideAvatar(event.x(), event.y())) return false;
        rotating = true;
        dragDistance = 0;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!rotating) return super.mouseDragged(event, dx, dy);
        dragDistance += Math.hypot(dx, dy);
        if (dragDistance >= 3) avatarYaw = net.minecraft.util.Mth.wrapDegrees(avatarYaw - (float) dx * 1.8F);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!rotating || event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return super.mouseReleased(event);
        rotating = false;
        if (dragDistance >= 3) return true;

        double x = event.x() - (left + (previewWidth + 4) / 2.0);
        double y = previewBottom - event.y();
        if (Math.abs(x) > figureSize * 1.4 || y < 0 || y > figureSize * 2.1) return true;
        String slot;
        if (y > figureSize * 1.52 && Math.abs(x) < figureSize * 0.36) {
            slot = "hat";
        } else if (rearView() && y > figureSize * 0.62
                && (y > figureSize * 1.16 || Math.abs(x) < figureSize * 0.32)) {
            slot = "back";
        } else if (Math.abs(x) >= figureSize * 0.32 && y < figureSize * 1.25 && y > figureSize * 0.4) {
            boolean mainRight = rearView() == (minecraft.player.getMainArm() == HumanoidArm.RIGHT);
            slot = (x > 0) == mainRight ? previewWeaponSlot() : "accessory";
        } else if (rearView()) {
            slot = "back";
        } else {
            return true;
        }
        if (inspected != null && inspected.slot.equals(slot)) return true;
        var id = triedWeapon != null && triedWeapon.slot.equals(slot) ? triedWeapon.id : Wardrobe.modelFor(slot);
        if (id != null) inspect(Entry.from(id), false);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (weaponPicker && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            weaponPicker = false;
            layout();
            return true;
        }
        if (inspected != null && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (adjusting) {
                Wardrobe.savePlacement();
                adjusting = false;
                previewCrouching = false;
                updatePreviewAsset();
            } else {
                if (inspected.equals(triedWeapon)) triedWeapon = null;
                clearInspection();
            }
            layout();
            return true;
        }
        if (searchBox != null && getFocused() == searchBox && event.key() == GLFW.GLFW_KEY_A
                && (event.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0) {
            searchBox.setCursorPosition(searchBox.getValue().length());
            searchBox.setHighlightPos(0);
            return true;
        }
        if (adjusting && inspected != null && !(getFocused() instanceof EditBox)) {
            if (event.key() == GLFW.GLFW_KEY_Z && (event.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0) {
                undoPlacement();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        if (resourceRevision != Wardrobe.resourceRevision) {
            filterChanged = false;
            init();
            return;
        }
        if (minecraft.player != null && minecraft.player.tickCount % 20 == 0) {
            var current = findIslandEquipped();
            if (!current.equals(islandEquipped)) {
                evolvedByBase.forEach((base, evolved) -> {
                    if (current.contains(evolved.id) && !islandEquipped.contains(evolved.id)) expandedSkins.add(base);
                });
                islandEquipped = current;
                layout();
            }
        }
        if (inspected != null && minecraft.player != null && minecraft.player.tickCount % 10 == 0) {
            inspectedStatus = cosmeticStatus(inspected);
        }
        if (filterChanged && --filterDelay <= 0) {
            filterChanged = false;
            layout();
        }
    }

    @Override
    public void removed() {
        Wardrobe.preferences.view = new WardrobePreferences.View(category, query, page, avatarYaw, weaponType);
        Wardrobe.save();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
