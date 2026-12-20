package island.wardrobe;

import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.component.CustomModelData;

public final class ChromaPalette {
    private static final int WHITE = 0xFFFFFFFF;
    static final ChromaPalette DEFAULT = fromColors(List.of(WHITE, WHITE, WHITE, WHITE));
    private final CustomModelData tint;

    private ChromaPalette(List<Integer> colors) {
        tint = new CustomModelData(List.of(), List.of(), List.of(), colors);
    }

    static ChromaPalette fromColors(List<?> colors) {
        if (colors.isEmpty()) return null;
        Integer[] normalized = {WHITE, WHITE, WHITE, WHITE};
        for (int i = 0; i < Math.min(colors.size(), normalized.length); i++) {
            if (!(colors.get(i) instanceof Integer color)) return null;
            normalized[i] = color | 0xFF000000;
        }
        return new ChromaPalette(List.of(normalized));
    }

    static ChromaPalette parse(String value) {
        if (value == null) return null;
        String[] fields = value.split(",", -1);
        if (fields.length != 4) return null;
        Integer[] colors = new Integer[4];
        for (int i = 0; i < fields.length; i++) {
            String hex = fields[i].strip();
            if (hex.startsWith("#")) hex = hex.substring(1);
            if (!hex.matches("[0-9A-Fa-f]{6}")) return null;
            colors[i] = Integer.parseInt(hex, 16);
        }
        return fromColors(List.of(colors));
    }

    CustomModelData modelData() {
        return tint;
    }

    List<Integer> colors() {
        return tint.colors();
    }

    String serialize() {
        return String.join(",", tint.colors().stream()
                .map(color -> String.format(Locale.ROOT, "%06X", color & 0xFFFFFF)).toList());
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChromaPalette palette && tint.equals(palette.tint);
    }

    @Override
    public int hashCode() {
        return tint.hashCode();
    }
}
