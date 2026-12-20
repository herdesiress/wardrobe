package island.wardrobe;

import island.wardrobe.hud.IslandHud;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class IslandActivity {
    private static final String DOJO = "PARKOUR_WARRIOR_DOJO";
    private static final Pattern STAGE = Pattern.compile("^\\[([A-Za-z0-9 -]{1,28})]$");
    private static final Pattern DECORATION = Pattern.compile("[\\p{Co}\\p{Cf}]");
    private static final ArrayDeque<String> matches = new ArrayDeque<>();
    private static final Map<String, Long> recentEliminations = new HashMap<>();
    private static String game = "";
    private static long began;
    private static int kills;
    private static int deaths;
    private static boolean finished;
    private static String result = "";
    private static String stage = "";
    private static String stageKey = "";
    private static String splitMap = "";
    private static long splitStarted;
    private static long dojoStarted;
    private static String lastSplit = "";
    private static long splitShownUntil;

    private IslandActivity() {}

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            String current = client.player != null && IslandHud.inIslandGame() ? IslandHud.islandGame() : "";
            if (current.equals(game)) return;
            if (!game.isEmpty() && !finished && !game.equals(DOJO)) saveMatch(client, false);
            game = current;
            began = System.nanoTime();
            kills = 0;
            deaths = 0;
            finished = false;
            result = "";
            recentEliminations.clear();
            resetDojo();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("island_wardrobe", "dojo_split"), (graphics, ticks) -> {
            if (!Wardrobe.preferences.dojoTimer || !dojo() || dojoStarted == 0) return;
            long now = System.nanoTime();
            String text = (stage.isEmpty() ? "Dojo" : stage) + "  " + time((now - dojoStarted) / 1_000_000);
            graphics.drawString(Minecraft.getInstance().font, text, 8, 10, 0xFFFFFFFF);
            if (now < splitShownUntil) graphics.drawString(Minecraft.getInstance().font, lastSplit, 8, 23, 0xFFDDDDDD);
        });
    }

    static List<String> matchHistory() {
        return List.copyOf(matches);
    }

    static String lastSplit() {
        return lastSplit;
    }

    static void elimination(Minecraft client, String victim, String killer) {
        if (client.player == null || !IslandTools.isIsland(client) || game.isEmpty() || game.equals(DOJO) || finished) return;
        String local = client.player.getGameProfile().name();
        if (victim.equalsIgnoreCase(killer) || !(local.equalsIgnoreCase(victim) || local.equalsIgnoreCase(killer))) return;
        long now = System.nanoTime();
        var key = victim.toLowerCase(Locale.ROOT) + ":" + killer.toLowerCase(Locale.ROOT);
        recentEliminations.values().removeIf(when -> now - when >= 1_000_000_000L);
        if (recentEliminations.putIfAbsent(key, now) != null) return;
        if (local.equalsIgnoreCase(victim)) deaths++;
        else kills++;
    }

    public static void title(Component title) {
        var client = Minecraft.getInstance();
        if (!IslandTools.isIsland(client) || game.isEmpty() || game.equals(DOJO) || finished) return;
        String text = DECORATION.matcher(title.getString()).replaceAll("").strip().toUpperCase(Locale.ROOT);
        switch (text) {
            case "VICTORY", "VICTORY!", "DEFEAT", "DEFEAT!", "DRAW" -> result = WardrobeScreen.titleCase(text.toLowerCase(Locale.ROOT));
            case "GAME OVER", "GAME OVER!" -> saveMatch(client, true);
            default -> { }
        }
    }

    private static void saveMatch(Minecraft client, boolean announce) {
        finished = true;
        long millis = (System.nanoTime() - began) / 1_000_000;
        if (millis < 5_000 && kills == 0 && deaths == 0 && !announce) return;
        String summary = WardrobeScreen.titleCase(game.toLowerCase(Locale.ROOT)) + " · "
                + (result.isEmpty() ? "Result unavailable" : result) + " · "
                + kills + " K / " + deaths + " D · " + time(millis);
        matches.addFirst(summary);
        if (matches.size() > 20) matches.removeLast();
        if (announce && Wardrobe.preferences.matchRecap && client.player != null) {
            client.gui.getChat().addMessage(Component.literal(summary));
        }
    }

    private static boolean dojo() {
        return DOJO.equals(IslandHud.islandGame()) && IslandTools.isIsland(Minecraft.getInstance());
    }

    public static void sound(Identifier sound) {
        if (!sound.getNamespace().equals("mcc") || !dojo()) return;
        switch (sound.getPath()) {
            case "games.global.countdown.go" -> {
                resetDojo();
                dojoStarted = System.nanoTime();
            }
            case "games.global.timer.round_end", "games.parkour_warrior.parkour_finish" -> finishSplit();
            case "games.parkour_warrior.mode_swap", "games.parkour_warrior.restart_course", "ui.queue_teleport" -> resetDojo();
            default -> { }
        }
    }

    public static void subtitle(Component title) {
        if (!dojo() || dojoStarted == 0) return;
        String raw = title.getString().strip();
        if (raw.length() <= 5 && raw.codePoints().anyMatch(point -> point >= 0xE1D5 && point <= 0xE1D9)) {
            finishSplit();
            return;
        }
        var found = STAGE.matcher(DECORATION.matcher(raw).replaceAll("").strip());
        if (!found.matches()) return;
        String supplied = found.group(1);
        var colors = new StringBuilder();
        title.visit((style, text) -> {
            if (style.getColor() != null) colors.append(Integer.toHexString(style.getColor().getValue())).append('.');
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        String key = supplied + ":" + colors;
        splitMap = IslandHud.islandMapId();
        if (splitStarted != 0 && stageKey.equals(key)) return;
        stage = supplied;
        stageKey = key;
        long now = System.nanoTime();
        splitStarted = Math.max(dojoStarted, now - 1_500_000_000L);
    }

    private static void finishSplit() {
        if (splitStarted == 0 || stageKey.isEmpty()) return;
        long now = System.nanoTime();
        long elapsed = (now - splitStarted) / 1_000_000;
        splitStarted = 0;
        if (elapsed <= 0 || elapsed > 600_000) return;
        var bests = Wardrobe.preferences.dojoBests;
        String key = splitMap.isBlank() ? "" : splitMap + ":" + stageKey;
        Long best = bests.get(key);
        lastSplit = stage + "  " + time(elapsed) + (best == null ? (key.isEmpty() ? "" : " · First split")
                : String.format(Locale.ROOT, " (%+.2fs)", (elapsed - best) / 1000.0));
        splitShownUntil = now + 4_000_000_000L;
        if (!key.isEmpty() && ((best == null && bests.size() < 256) || (best != null && elapsed < best))) {
            bests.put(key, elapsed);
            Wardrobe.save();
        }
    }

    private static void resetDojo() {
        stage = "";
        stageKey = "";
        splitMap = "";
        splitStarted = 0;
        dojoStarted = 0;
        splitShownUntil = 0;
    }

    static String time(long millis) {
        return String.format(Locale.ROOT, "%d:%05.2f", millis / 60_000, (millis % 60_000) / 1000.0);
    }
}
