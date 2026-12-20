package island.wardrobe;

import java.util.Locale;
import java.util.Map;

final class WeaponSkinNames {
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("axes/forgotten_axe", "Banisher Battle Axe"),
            Map.entry("axes/cards_axe", "Dealer's Axe"),
            Map.entry("axes/electrical_guitar", "Rockstar Axe"),
            Map.entry("axes/egg_pan", "Egg Pan Axe"),
            Map.entry("bows/angled_bow", "Arched Bow"),
            Map.entry("bows/crows_spirit", "Crow's Spirit"),
            Map.entry("bows/poseidons_bow", "Poseidon's Bow"),
            Map.entry("daggers/flame_duck", "Flame Duckling Dagger"),
            Map.entry("daggers/temple_dagger", "Templar Dagger"),
            Map.entry("heavy_crossbows/battle_drums", "Battle Drums Heavy Crossbow"),
            Map.entry("heavy_crossbows/dragon_heavy_crossbow", "Great Dragon"),
            Map.entry("short_bows/crystal_ice", "Arctic Knight Shortbow"),
            Map.entry("short_bows/volter_shortbow", "Tesla Shortbow"),
            Map.entry("swords/blossom_wisp_blade", "Blossom Blade"),
            Map.entry("swords/knight_sword", "Knightly Blade"),
            Map.entry("swords/kraken_hook", "Kraken's Hook"),
            Map.entry("swords/sentinel_sword", "Sentinel Slicer"),
            Map.entry("swords/super_light_blade", "Grand Light Blade")
    );

    private static final java.util.regex.Pattern WORD_SEPARATOR = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]+");

    private WeaponSkinNames() {}

    static String display(String type, String family, String fallback) {
        return NAMES.getOrDefault(type + "/" + family, fallback);
    }

    static boolean matches(String search, String[] terms) {
        for (String term : terms) {
            if (!search.contains(term)) return false;
        }
        return true;
    }

    static String searchText(String text) {
        String plain = text.toLowerCase(Locale.ROOT).replace("'", "").replace("’", "");
        return WORD_SEPARATOR.matcher(plain).replaceAll(" ").strip();
    }
}
