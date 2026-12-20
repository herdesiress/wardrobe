package island.wardrobe;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

final class WardrobePreferences {
    static final String PREFIX = "qol.";
    record View(int category, String query, int page, float yaw, String weapon) {}
    record Outfit(Map<String, String> models, Map<String, String> placements) {
        Outfit {
            models = Map.copyOf(models);
            placements = Map.copyOf(placements);
        }
    }

    private final LinkedHashSet<String> favorites = new LinkedHashSet<>();
    private final ArrayList<String> recent = new ArrayList<>();
    private final TreeMap<String, Outfit> outfits = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    View view = new View(0, "", 0, 158, "");
    boolean overrides = true;
    boolean shareLooks;
    boolean muteUpdates;
    boolean relaunchAfterUpdate;
    boolean matchRecap = true;
    boolean dojoTimer = true;
    String pinnedWeapon = "";
    final Map<String, Long> dojoBests = new TreeMap<>();
    final java.util.EnumSet<IslandConveniences.Feature> conveniences =
            java.util.EnumSet.complementOf(java.util.EnumSet.of(IslandConveniences.Feature.TAB_PING));
    String relayUrl = "";
    String relayToken = "";
    String sharedCountry = "";
    String incomingLanguage = "";
    String outgoingLanguage = "";
    String killEffect = "";
    enum EffectMode { FIXED, SHUFFLE_ALL, SHUFFLE_FAVORITES }
    EffectMode effectMode = EffectMode.FIXED;
    final Map<String, ChromaPalette> chromas = new TreeMap<>();
    final Map<String, String> killEffectBySkin = new TreeMap<>();

    boolean favorite(String id) {
        return favorites.contains(id);
    }

    void toggleFavorite(String id) {
        if (!favorites.remove(id)) favorites.add(id);
    }

    List<String> recent() {
        return List.copyOf(recent);
    }

    void opened(String id) {
        recent.remove(id);
        recent.addFirst(id);
        if (recent.size() > 24) recent.removeLast();
    }

    List<String> outfitNames() {
        return List.copyOf(outfits.keySet());
    }

    Outfit outfit(String name) {
        return outfits.get(name);
    }

    boolean saveOutfit(String name, Outfit outfit) {
        if (name.isBlank() || name.length() > 32 || outfits.containsKey(name)) return false;
        outfits.put(name, outfit);
        return true;
    }

    void load(Properties source) {
        favorites.clear();
        recent.clear();
        outfits.clear();
        for (String id : source.getProperty(PREFIX + "favorites", "").split(",")) {
            if (!id.isBlank()) favorites.add(id);
        }
        for (String id : source.getProperty(PREFIX + "recent", "").split(",")) {
            if (!id.isBlank() && !recent.contains(id) && recent.size() < 24) recent.add(id);
        }
        view = new View(integer(source, "category", 0), source.getProperty(PREFIX + "query", ""),
                integer(source, "page", 0), rotation(source), source.getProperty(PREFIX + "weapon", ""));
        for (var feature : IslandConveniences.Feature.values()) {
            boolean defaultEnabled = feature != IslandConveniences.Feature.TAB_PING;
            if (Boolean.parseBoolean(source.getProperty(PREFIX + "convenience." + feature.name(),
                    Boolean.toString(defaultEnabled)))) {
                conveniences.add(feature);
            } else {
                conveniences.remove(feature);
            }
        }
        matchRecap = Boolean.parseBoolean(source.getProperty(PREFIX + "matchRecap", "true"));
        dojoTimer = Boolean.parseBoolean(source.getProperty(PREFIX + "dojoTimer", "true"));
        pinnedWeapon = source.getProperty(PREFIX + "pinnedWeapon", "");
        dojoBests.clear();
        String splitPrefix = PREFIX + "dojoBest.";
        for (String key : source.stringPropertyNames()) {
            if (!key.startsWith(splitPrefix) || dojoBests.size() >= 256) continue;
            try {
                long time = Long.parseLong(source.getProperty(key));
                if (time > 0 && time <= 600_000) dojoBests.put(key.substring(splitPrefix.length()), time);
            } catch (NumberFormatException ignored) {
            }
        }
        muteUpdates = Boolean.parseBoolean(source.getProperty(PREFIX + "muteUpdates", "false"));
        relaunchAfterUpdate = Boolean.parseBoolean(source.getProperty(PREFIX + "relaunchAfterUpdate", "false"));
        shareLooks = Boolean.parseBoolean(source.getProperty(PREFIX + "shareLooks", "false"));
        relayUrl = source.getProperty(PREFIX + "relayUrl", "");
        relayToken = source.getProperty(PREFIX + "relayToken", "");
        sharedCountry = CountryFlags.normalize(source.getProperty(PREFIX + "sharedCountry", ""));
        incomingLanguage = ChatTranslation.language(source.getProperty(PREFIX + "incomingLanguage", ""));
        outgoingLanguage = ChatTranslation.language(source.getProperty(PREFIX + "outgoingLanguage", ""));
        overrides = Boolean.parseBoolean(source.getProperty(PREFIX + "overrides", "true"));
        killEffect = source.getProperty(PREFIX + "killEffect", "");
        String fallbackMode = Boolean.parseBoolean(source.getProperty(PREFIX + "killEffectRandom", "false"))
                ? EffectMode.SHUFFLE_FAVORITES.name() : EffectMode.FIXED.name();
        try {
            effectMode = EffectMode.valueOf(source.getProperty(PREFIX + "killEffectMode", fallbackMode));
        } catch (IllegalArgumentException ignored) {
            effectMode = EffectMode.FIXED;
        }
        killEffectBySkin.clear();
        String skinPrefix = PREFIX + "killEffectSkin.";
        for (String key : source.stringPropertyNames()) {
            if (key.startsWith(skinPrefix)) {
                killEffectBySkin.put(key.substring(skinPrefix.length()), source.getProperty(key));
            }
        }
        chromas.clear();
        String chromaPrefix = PREFIX + "chroma.";
        for (String key : source.stringPropertyNames()) {
            if (!key.startsWith(chromaPrefix)) continue;
            var palette = ChromaPalette.parse(source.getProperty(key));
            if (palette != null && !palette.equals(ChromaPalette.DEFAULT)) {
                chromas.put(key.substring(chromaPrefix.length()), palette);
            }
        }
        String outfitPrefix = PREFIX + "outfit.";
        for (String key : source.stringPropertyNames()) {
            if (!key.startsWith(outfitPrefix) || !key.endsWith(".name")) continue;
            String prefix = key.substring(0, key.length() - 4);
            String name = source.getProperty(key);
            if (name.isBlank() || name.length() > 32) continue;
            var models = new TreeMap<String, String>();
            var placements = new TreeMap<String, String>();
            for (String property : source.stringPropertyNames()) {
                if (property.startsWith(prefix + "model.")) {
                    models.put(property.substring((prefix + "model.").length()), source.getProperty(property));
                } else if (property.startsWith(prefix + "placement.")) {
                    placements.put(property.substring((prefix + "placement.").length()), source.getProperty(property));
                }
            }
            outfits.put(name, new Outfit(models, placements));
        }
    }

    void store(Properties target) {
        target.setProperty(PREFIX + "favorites", String.join(",", favorites));
        target.setProperty(PREFIX + "recent", String.join(",", recent));
        target.setProperty(PREFIX + "category", Integer.toString(view.category()));
        target.setProperty(PREFIX + "query", view.query());
        target.setProperty(PREFIX + "page", Integer.toString(view.page()));
        target.setProperty(PREFIX + "yaw", Float.toString(view.yaw()));
        target.setProperty(PREFIX + "weapon", view.weapon());
        for (var feature : IslandConveniences.Feature.values()) {
            target.setProperty(PREFIX + "convenience." + feature.name(), Boolean.toString(conveniences.contains(feature)));
        }
        target.setProperty(PREFIX + "matchRecap", Boolean.toString(matchRecap));
        target.setProperty(PREFIX + "dojoTimer", Boolean.toString(dojoTimer));
        target.setProperty(PREFIX + "pinnedWeapon", pinnedWeapon);
        dojoBests.forEach((stage, time) -> target.setProperty(PREFIX + "dojoBest." + stage, Long.toString(time)));
        target.setProperty(PREFIX + "muteUpdates", Boolean.toString(muteUpdates));
        target.setProperty(PREFIX + "relaunchAfterUpdate", Boolean.toString(relaunchAfterUpdate));
        target.setProperty(PREFIX + "shareLooks", Boolean.toString(shareLooks));
        target.setProperty(PREFIX + "relayUrl", relayUrl);
        target.setProperty(PREFIX + "relayToken", relayToken);
        target.setProperty(PREFIX + "sharedCountry", sharedCountry);
        target.setProperty(PREFIX + "incomingLanguage", incomingLanguage);
        target.setProperty(PREFIX + "outgoingLanguage", outgoingLanguage);
        target.setProperty(PREFIX + "overrides", Boolean.toString(overrides));
        target.setProperty(PREFIX + "killEffect", killEffect);
        target.setProperty(PREFIX + "killEffectMode", effectMode.name());
        killEffectBySkin.forEach((skin, effect) -> target.setProperty(PREFIX + "killEffectSkin." + skin, effect));
        chromas.forEach((skin, palette) -> target.setProperty(PREFIX + "chroma." + skin, palette.serialize()));
        outfits.forEach((name, outfit) -> {
            String key = PREFIX + "outfit." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(name.getBytes(StandardCharsets.UTF_8)) + ".";
            target.setProperty(key + "name", name);
            outfit.models().forEach((slot, id) -> target.setProperty(key + "model." + slot, id));
            outfit.placements().forEach((id, placement) -> target.setProperty(key + "placement." + id, placement));
        });
    }

    private static int integer(Properties source, String key, int fallback) {
        try {
            return Math.max(0, Integer.parseInt(source.getProperty(PREFIX + key)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static float rotation(Properties source) {
        try {
            float yaw = Float.parseFloat(source.getProperty(PREFIX + "yaw", "158"));
            return Float.isFinite(yaw) ? yaw % 360 : 158;
        } catch (NumberFormatException ignored) {
            return 158;
        }
    }
}
