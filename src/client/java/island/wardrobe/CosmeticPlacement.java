package island.wardrobe;

import net.minecraft.resources.Identifier;

public record CosmeticPlacement(float side, float height, float depth, float scale) {
    public static final CosmeticPlacement DEFAULT = new CosmeticPlacement(0, 0, 0, 1);
    static final float MIN_OFFSET = -0.75F;
    static final float MAX_OFFSET = 0.75F;
    static final float MIN_SCALE = 0.5F;
    static final float MAX_SCALE = 1.75F;

    public CosmeticPlacement {
        side = bounded(side, MIN_OFFSET, MAX_OFFSET, 0);
        height = bounded(height, MIN_OFFSET, MAX_OFFSET, 0);
        depth = bounded(depth, MIN_OFFSET, MAX_OFFSET, 0);
        scale = bounded(scale, MIN_SCALE, MAX_SCALE, 1);
    }

    static CosmeticPlacement defaultFor(Identifier id) {
        if (id == null) return DEFAULT;
        String[] parts = id.getPath().split("/");
        if (parts.length >= 4 && parts[2].equals("back")
                && (parts[3].equals("wings") || parts[3].endsWith("_wings"))) {
            return new CosmeticPlacement(0, 0.25F, 0, 1);
        }
        return DEFAULT;
    }

    private static float bounded(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }

    static CosmeticPlacement read(String value, CosmeticPlacement fallback) {
        if (value == null) return fallback;
        var coordinates = value.split(",");
        if (coordinates.length != 4) return fallback;
        try {
            return new CosmeticPlacement(Float.parseFloat(coordinates[0]), Float.parseFloat(coordinates[1]),
                    Float.parseFloat(coordinates[2]), Float.parseFloat(coordinates[3]));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    String serialize() {
        return side + "," + height + "," + depth + "," + scale;
    }
}
