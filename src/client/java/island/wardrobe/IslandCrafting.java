package island.wardrobe;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

final class IslandCrafting {
    private record Trident(Method playerState, Method notifications, Method assembler, Method fusion,
                           Method item, Method number, Method end, Method finished, Object config, Method enabled) {}
    private static Trident trident;
    private static boolean attempted;

    private IslandCrafting() {}

    private static void connect() {
        attempted = true;
        if (!FabricLoader.getInstance().isModLoaded("trident")) return;
        try {
            String prefix = "cc.pe3epwithyou.trident.";
            var utils = Class.forName(prefix + "utils.UtilsKt");
            var player = Class.forName(prefix + "state.PlayerState");
            var crafting = Class.forName(prefix + "state.CraftingNotifications");
            var entry = Class.forName(prefix + "feature.crafting.CraftingNotifications$Notification");
            var global = Class.forName(prefix + "config.Config$Global");
            trident = new Trident(utils.getMethod("playerState"), player.getMethod("getCraftingNotifications"),
                    crafting.getMethod("getAssembler"), crafting.getMethod("getFusion"), entry.getMethod("getItemName"),
                    entry.getMethod("getCount"), entry.getMethod("getEndTime"), entry.getMethod("isFinished"),
                    global.getField("INSTANCE").get(null), global.getMethod("getCraftingNotifications"));
        } catch (ReflectiveOperationException | LinkageError error) {
            LoggerFactory.getLogger("Island Wardrobe").warn("Trident crafting status unavailable", error);
        }
    }

    static List<String> status() {
        if (!attempted) connect();
        if (trident == null) return List.of("Crafting status requires compatible Trident.");
        try {
            boolean active = Boolean.TRUE.equals(trident.enabled().invoke(trident.config()));
            if (!active) return List.of("Enable Crafting Notifications in Trident.", "Then open your Assembler or Fusion Forge.");
            var player = trident.playerState().invoke(null);
            if (player == null) return List.of("Join Island to see your crafting jobs.");
            var crafts = trident.notifications().invoke(player);
            var rows = new ArrayList<String>();
            append(rows, (List<?>) trident.assembler().invoke(crafts), "Assembler");
            append(rows, (List<?>) trident.fusion().invoke(crafts), "Fusion Forge");
            if (rows.isEmpty()) return List.of("No tracked jobs.", "Open your Assembler or Fusion Forge on Island.");
            return List.copyOf(rows);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            return List.of("Crafting status is unavailable right now.");
        }
    }

    private static void append(List<String> rows, List<?> jobs, String source) throws ReflectiveOperationException {
        long now = System.currentTimeMillis();
        for (var job : jobs) {
            if (rows.size() >= 24) return;
            var end = (Long) trident.end().invoke(job);
            boolean ready = Boolean.TRUE.equals(trident.finished().invoke(job)) || (end != null && end <= now);
            String status = ready ? "Ready" : end == null ? "Pending" : remaining(end - now);
            rows.add(source + " · " + trident.item().invoke(job) + " ×" + trident.number().invoke(job) + " · " + status);
        }
    }

    static String remaining(long millis) {
        long minutes = Math.max(1, (millis + 59_999) / 60_000);
        return minutes >= 60 ? minutes / 60 + "h " + minutes % 60 + "m" : minutes + "m";
    }
}
