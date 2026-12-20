package island.wardrobe;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class CountryFlags {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("island_wardrobe", "textures/gui/country_flags.png");
    private static final Map<String, Integer> FLAGS = loadFlags();
    private static final int COLUMNS = 16;
    private static final int WIDTH = 10;
    private static final int HEIGHT = 7;

    private CountryFlags() {}

    private static Map<String, Integer> loadFlags() {
        try (var file = CountryFlags.class.getResourceAsStream("/assets/island_wardrobe/flags.txt")) {
            if (file == null) return Map.of();
            String[] codes = new String(file.readAllBytes(), StandardCharsets.US_ASCII).strip().split(" ");
            var flags = new HashMap<String, Integer>();
            for (int i = 0; i < codes.length; i++) flags.put(codes[i], i);
            return Map.copyOf(flags);
        } catch (IOException error) {
            return Map.of();
        }
    }

    static String normalize(String code) {
        if (code == null || code.length() != 2) return "";
        String value = code.toLowerCase(Locale.ROOT);
        return FLAGS.containsKey(value) ? value : "";
    }

    public static boolean draw(GuiGraphics graphics, String code, int x, int y) {
        Integer index = FLAGS.get(code);
        if (index == null) return false;
        int u = index % COLUMNS * WIDTH;
        int v = index / COLUMNS * HEIGHT;
        int atlasHeight = (FLAGS.size() + COLUMNS - 1) / COLUMNS * HEIGHT;
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, u, v, WIDTH, HEIGHT, COLUMNS * WIDTH, atlasHeight);
        return true;
    }
}
