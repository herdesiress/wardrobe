package island.wardrobe.hud;

import java.util.EnumMap;
import java.util.Properties;

final class HudLayout {
    enum Activity {
        LOBBY("Lobby"), GAMES("Games"), FISHING("Fishing");

        final String label;

        Activity(String label) {
            this.label = label;
        }
    }

    enum Panel {
        KILLFEED("Trident killfeed", Activity.GAMES, 1, .13F, 175, 72),
        QUESTS("Trident quests", Activity.GAMES, 0, .22F, 160, 74),
        SUPPLIES("Trident supplies", Activity.FISHING, 1, .15F, 145, 56),
        WAYFINDER("Trident wayfinder", Activity.FISHING, 1, .48F, 145, 58),
        RESEARCH("Trident research", Activity.FISHING, 1, .75F, 130, 48),
        CATCHES("Fishing record", Activity.FISHING, 0, 0, 118, 95),
        GEAR("Fishing equipment", Activity.FISHING, .50F, 1, 190, 25);

        final String label;
        final Activity home;
        final float fallbackX;
        final float fallbackY;
        final int width;
        final int height;

        Panel(String label, Activity home, float fallbackX, float fallbackY, int width, int height) {
            this.label = label;
            this.home = home;
            this.fallbackX = fallbackX;
            this.fallbackY = fallbackY;
            this.width = width;
            this.height = height;
        }
    }

    record Bounds(float x, float y, float width, float height) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    record Setting(boolean visible, boolean custom, float x, float y, float scale) {
        Setting {
            x = clamped(x, 0, 1, 0);
            y = clamped(y, 0, 1, 0);
            scale = clamped(scale, .5F, 2, 1);
        }

        Setting visible(boolean value) {
            return new Setting(value, custom, x, y, scale);
        }

        Bounds target(Bounds origin, int width, int height) {
            if (!custom) return origin;
            float w = origin.width * scale;
            float h = origin.height * scale;
            return new Bounds(x * Math.max(0, width - w), y * Math.max(0, height - h), w, h);
        }

        Setting position(Bounds origin, int width, int height, float left, float top, float zoom) {
            float size = clamped(zoom, .5F, 2, 1);
            return new Setting(visible, true,
                    left / Math.max(1, width - origin.width * size),
                    top / Math.max(1, height - origin.height * size), size);
        }
    }

    private final EnumMap<Activity, EnumMap<Panel, Setting>> profiles = new EnumMap<>(Activity.class);
    boolean automatic = true;
    Activity manual = Activity.LOBBY;

    HudLayout() {
        for (var activity : Activity.values()) profiles.put(activity, new EnumMap<>(Panel.class));
    }

    static Activity detect(String game) {
        return switch (game) {
            case "", "HUB" -> Activity.LOBBY;
            case "FISHING" -> Activity.FISHING;
            default -> Activity.GAMES;
        };
    }

    Setting get(Activity activity, Panel panel) {
        var custom = profiles.get(activity).get(panel);
        return custom == null ? defaults(activity, panel) : custom;
    }

    void set(Activity activity, Panel panel, Setting setting) {
        if (setting.equals(defaults(activity, panel))) profiles.get(activity).remove(panel);
        else profiles.get(activity).put(panel, setting);
    }

    Setting defaults(Activity activity, Panel panel) {
        return new Setting(activity == panel.home, false, 0, 0, 1);
    }

    void read(Properties properties) {
        automatic = Boolean.parseBoolean(properties.getProperty("automatic", "true"));
        try {
            manual = Activity.valueOf(properties.getProperty("manual", "LOBBY"));
        } catch (IllegalArgumentException ignored) {
            manual = Activity.LOBBY;
        }
        for (var activity : Activity.values()) {
            profiles.get(activity).clear();
            for (var panel : Panel.values()) {
                String data = properties.getProperty(activity.name() + "." + panel.name());
                if (data == null) continue;
                var fields = data.split(",");
                if (fields.length != 5) continue;
                try {
                    set(activity, panel, new Setting(Boolean.parseBoolean(fields[0]), Boolean.parseBoolean(fields[1]),
                            Float.parseFloat(fields[2]), Float.parseFloat(fields[3]), Float.parseFloat(fields[4])));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    Properties write() {
        var properties = new Properties();
        properties.setProperty("automatic", Boolean.toString(automatic));
        properties.setProperty("manual", manual.name());
        profiles.forEach((activity, settings) -> settings.forEach((panel, s) ->
                properties.setProperty(activity.name() + "." + panel.name(), s.visible + "," + s.custom + ","
                        + s.x + "," + s.y + "," + s.scale)));
        return properties;
    }

    private static float clamped(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }
}
