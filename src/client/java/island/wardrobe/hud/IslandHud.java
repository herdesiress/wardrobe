package island.wardrobe.hud;

import island.wardrobe.IslandTools;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.Properties;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

import static island.wardrobe.hud.HudLayout.*;

public final class IslandHud {
    private static final HudLayout LAYOUT = new HudLayout();
    private static final EnumMap<Panel, Bounds> SEEN = new EnumMap<>(Panel.class);
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("island-hud.properties");
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("Island HUD");
    private static String gameName = "";
    private static Activity detected = Activity.LOBBY;
    private static boolean onIsland;
    private static Lookup trident;
    private static Lookup tridentGameState;
    private static Method mapId;
    private static Lookup fishing;
    private static Field recordX;
    private static Field recordY;
    private static Field recordScale;
    private static int nextPoll;

    private record Lookup(Object target, Method getter) {
        Object read() throws ReflectiveOperationException {
            return getter.invoke(target);
        }
    }

    private IslandHud() {}

    public static void register() {
        if (Files.isRegularFile(FILE)) {
            try (var input = Files.newInputStream(FILE)) {
                var settings = new Properties();
                settings.load(input);
                LAYOUT.read(settings);
            } catch (IOException | IllegalArgumentException error) {
                LOGGER.warn("Could not load HUD layout", error);
            }
        }
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> connectModules());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (--nextPoll > 0) return;
            nextPoll = 10;
            boolean connected = IslandTools.isIsland(client);
            if (onIsland && !connected) SEEN.clear();
            onIsland = connected;
            gameName = connected ? gameFromTrident() : "";
            detected = HudLayout.detect(gameName);
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
                dispatcher.register(ClientCommandManager.literal("islandhud").executes(context -> {
                    var client = Minecraft.getInstance();
                    client.execute(() -> open(client, null));
                    return 1;
                })));
    }

    public static void open(Minecraft client, Screen parent) {
        client.setScreen(new HudEditorScreen(parent));
    }

    private static void connectModules() {
        if (FabricLoader.getInstance().isModLoaded("trident")) {
            try {
                Class<?> state = Class.forName("cc.pe3epwithyou.trident.state.MCCIState");
                trident = new Lookup(state.getField("INSTANCE").get(null), state.getMethod("getGame"));
            } catch (ReflectiveOperationException | LinkageError error) {
                LOGGER.warn("Trident activity detection unavailable", error);
            }
        }
        if (trident != null) {
            try {
                var getter = trident.target().getClass().getMethod("getGameState");
                tridentGameState = new Lookup(trident.target(), getter);
                mapId = getter.getReturnType().getMethod("mapId");
            } catch (ReflectiveOperationException | LinkageError error) {
                tridentGameState = null;
                LOGGER.warn("Island map identification unavailable", error);
            }
        }
        if (!FabricLoader.getInstance().isModLoaded("compact-fishing-message")) return;
        try {
            Class<?> config = Class.forName("starship.cfm.modMenu.ConfigData");
            fishing = new Lookup(null, config.getMethod("getInstance"));
            recordX = config.getField("fishRecordRenderTextX");
            recordY = config.getField("fishRecordRenderTextY");
            recordScale = config.getField("fishRecordRenderScale");
        } catch (ReflectiveOperationException | LinkageError error) {
            fishing = null;
            LOGGER.warn("Fishing record will use the default layout anchor", error);
        }
        wrapFishing("fish-record-layer", Panel.CATCHES);
        wrapFishing("fish-augment-layer", Panel.GEAR);
    }

    private static void wrapFishing(String id, Panel panel) {
        HudElementRegistry.replaceElement(Identifier.fromNamespaceAndPath("fish-helper", id), original ->
                (graphics, delta) -> {
                    if (!managed()) {
                        original.render(graphics, delta);
                        return;
                    }
                    var origin = defaults(panel, graphics.guiWidth(), graphics.guiHeight());
                    var transform = transform(panel, origin, graphics.guiWidth(), graphics.guiHeight());
                    if (transform.visible()) {
                        if (!transform.changed()) {
                            original.render(graphics, delta);
                            return;
                        }
                        var pose = graphics.pose();
                        pose.pushMatrix();
                        try {
                            transform.apply(graphics);
                            original.render(graphics, delta);
                        } finally {
                            pose.popMatrix();
                        }
                    }
                });
    }

    private static String gameFromTrident() {
        if (trident == null) return "";
        try {
            var game = trident.read();
            return game instanceof Enum<?> state ? state.name() : "";
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Trident activity detection stopped", error);
            trident = null;
            return "";
        }
    }

    public static String islandMapId() {
        if (!onIsland || tridentGameState == null) return "";
        try {
            var state = tridentGameState.read();
            if (state != null && mapId.invoke(state) instanceof String id) return id;
        } catch (ReflectiveOperationException | LinkageError error) {
            tridentGameState = null;
            LOGGER.warn("Island map identification stopped", error);
        }
        return "";
    }

    public static String islandGame() {
        return gameName;
    }

    public static boolean inIslandGame() {
        return onIsland && detected == Activity.GAMES;
    }

    static boolean managed() {
        return onIsland || Minecraft.getInstance().screen instanceof HudEditorScreen;
    }

    static Activity active() {
        return LAYOUT.automatic ? detected : LAYOUT.manual;
    }

    private static Activity renderActivity() {
        return Minecraft.getInstance().screen instanceof HudEditorScreen editor ? editor.activity() : active();
    }

    static HudLayout layout() {
        return LAYOUT;
    }

    static void save() {
        Path staged = null;
        try {
            Files.createDirectories(FILE.getParent());
            staged = Files.createTempFile(FILE.getParent(), "island-hud-", ".tmp");
            try (var stream = Files.newOutputStream(staged)) {
                LAYOUT.write().store(stream, null);
            }
            try {
                Files.move(staged, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(staged, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException error) {
            LOGGER.warn("Could not save HUD layout", error);
        } finally {
            if (staged != null) {
                try {
                    Files.deleteIfExists(staged);
                } catch (IOException error) {
                    LOGGER.debug("Could not remove HUD staging file", error);
                }
            }
        }
    }

    static Bounds origin(Panel panel, int width, int height) {
        var previous = SEEN.get(panel);
        return previous == null ? defaults(panel, width, height) : previous;
    }

    private static Bounds defaults(Panel panel, int width, int height) {
        if (panel == Panel.GEAR) return new Bounds(width / 2 - 80, height - 65, panel.width, panel.height);
        if (panel == Panel.CATCHES && fishing != null) {
            try {
                var config = fishing.read();
                if (config != null) {
                    float scale = recordScale.getFloat(config);
                    if (Float.isFinite(scale) && scale > 0) {
                        return new Bounds(recordX.getInt(config), recordY.getInt(config),
                                panel.width * scale, panel.height * scale);
                    }
                }
            } catch (ReflectiveOperationException | LinkageError error) {
                LOGGER.warn("Fishing record anchor unavailable", error);
                fishing = null;
            }
        }
        return new Bounds(panel.fallbackX * Math.max(0, width - panel.width),
                panel.fallbackY * Math.max(0, height - panel.height), panel.width, panel.height);
    }

    public static Transform dialog(Object dialog, boolean rendering) {
        if (!managed() || !(dialog instanceof AbstractWidget widget)) return null;
        Panel panel = switch (dialog.getClass().getName()) {
            case "cc.pe3epwithyou.trident.interfaces.killfeed.KillFeedDialog" -> Panel.KILLFEED;
            case "cc.pe3epwithyou.trident.interfaces.questing.QuestingDialog" -> Panel.QUESTS;
            case "cc.pe3epwithyou.trident.interfaces.fishing.SuppliesDialog" -> Panel.SUPPLIES;
            case "cc.pe3epwithyou.trident.interfaces.fishing.WayfinderDialog" -> Panel.WAYFINDER;
            case "cc.pe3epwithyou.trident.interfaces.fishing.ResearchDialog" -> Panel.RESEARCH;
            default -> null;
        };
        if (panel == null) return null;
        var window = Minecraft.getInstance().getWindow();
        int width = window.getGuiScaledWidth();
        int height = window.getGuiScaledHeight();
        var origin = widget.getWidth() > 2 && widget.getHeight() > 2
                ? new Bounds(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight())
                : defaults(panel, width, height);
        if (rendering && widget.getWidth() > 2 && widget.getHeight() > 2) SEEN.put(panel, origin);
        return transform(panel, origin, width, height);
    }

    private static Transform transform(Panel panel, Bounds origin, int width, int height) {
        var activity = renderActivity();
        if (panel == Panel.KILLFEED && LAYOUT.automatic
                && !(Minecraft.getInstance().screen instanceof HudEditorScreen)) activity = Activity.GAMES;
        var state = LAYOUT.get(activity, panel);
        return new Transform(state.visible(), state.custom(), origin,
                state.target(origin, width, height), state.custom() ? state.scale() : 1);
    }

    public record Transform(boolean visible, boolean changed, Bounds origin, Bounds target, float scale) {
        public double originalX(double x) {
            return origin.x() + (x - target.x()) / scale;
        }

        public double originalY(double y) {
            return origin.y() + (y - target.y()) / scale;
        }

        public void apply(GuiGraphics graphics) {
            var pose = graphics.pose();
            pose.translate(target.x(), target.y());
            pose.scale(scale, scale);
            pose.translate(-origin.x(), -origin.y());
        }
    }
}
