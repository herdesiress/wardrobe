package island.wardrobe;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.LoggerFactory;

final class TridentKillfeed {
    private static final String TRIDENT = "cc.pe3epwithyou.trident.";
    private static final String KEY = "killfeed";
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("Island killfeed");
    private static Api api;
    private static Object fallbackDialog;

    private record Api(Object config, Method enabled, Object lifecycle, Method widgets, Method add,
                       Object dialogs, Method get, Method open, Method close, Constructor<?> dialog,
                       Constructor<?> widget, Object melee, Object range, Object colors,
                       Method victim, Method attacker) {}

    private TridentKillfeed() {}

    static void connect() {
        if (!FabricLoader.getInstance().isModLoaded("trident")) return;
        try {
            var config = type("config.Config$KillFeed");
            var lifecycle = type("feature.killfeed.KillfeedLifecycle$Companion");
            var collection = type("interfaces.DialogCollection");
            var dialogBase = type("interfaces.shared.TridentDialog");
            var dialog = type("interfaces.killfeed.KillFeedDialog");
            var widget = type("interfaces.killfeed.widgets.KillWidget");
            var method = type("feature.killfeed.KillMethod");
            var pair = Class.forName("kotlin.Pair");
            api = new Api(config.getField("INSTANCE").get(null), config.getMethod("getEnabled"),
                    type("feature.killfeed.KillfeedLifecycle").getField("Companion").get(null),
                    lifecycle.getMethod("getKillWidgets"), lifecycle.getMethod("addKill", widget),
                    collection.getField("INSTANCE").get(null), collection.getMethod("get", String.class),
                    collection.getMethod("open", String.class, dialogBase), collection.getMethod("close", String.class),
                    dialog.getConstructor(int.class, int.class, String.class),
                    widget.getConstructor(String.class, method, String.class, pair, int.class, boolean.class),
                    method.getField("MELEE").get(null), method.getField("RANGE").get(null),
                    pair.getConstructor(Object.class, Object.class).newInstance(0x806F95C0, 0x806C7480),
                    widget.getMethod("getVictim"), widget.getMethod("getAttacker"));
            ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> cleanUp());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LOG.warn("Could not connect to the original Trident killfeed", error);
        }
    }

    static void supplyMissingRow(Minecraft client, KillEffects.ChatKill kill) {
        var current = api;
        if (current == null || client.player == null || !IslandTools.isIsland(client)) return;
        try {
            if (!Boolean.TRUE.equals(current.enabled.invoke(current.config))) return;
            if (current.get.invoke(current.dialogs, KEY) == null) {
                int width = client.getWindow().getGuiScaledWidth();
                fallbackDialog = current.dialog.newInstance(Math.max(0, width - 175), 20, KEY);
                current.open.invoke(current.dialogs, KEY, fallbackDialog);
            }
            var rows = (Map<?, ?>) current.widgets.invoke(current.lifecycle);
            long now = System.currentTimeMillis();
            for (var entry : rows.entrySet()) {
                if (!(entry.getKey() instanceof Long timestamp) || now - timestamp > 550) continue;
                Object row = entry.getValue();
                if (kill.victim().equalsIgnoreCase((String) current.victim.invoke(row))
                        && kill.killer().equalsIgnoreCase((String) current.attacker.invoke(row))) return;
            }
            Object widget = current.widget.newInstance(kill.victim(),
                    kill.kind().equals("RANGE") ? current.range : current.melee, kill.killer(), current.colors, 0, false);
            current.add.invoke(current.lifecycle, widget);
            LOG.debug("Added missing {} row to Trident's killfeed", kill.kind());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LOG.warn("Trident killfeed fallback stopped", error);
            api = null;
        }
    }

    private static void cleanUp() {
        var current = api;
        try {
            if (current != null && fallbackDialog != null && current.get.invoke(current.dialogs, KEY) == fallbackDialog) {
                current.close.invoke(current.dialogs, KEY);
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LOG.debug("Could not close the fallback killfeed", error);
        } finally {
            fallbackDialog = null;
        }
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(TRIDENT + name);
    }
}
