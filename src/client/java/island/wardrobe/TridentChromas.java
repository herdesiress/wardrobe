package island.wardrobe;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

final class TridentChromas {
    record Preset(String label, ChromaPalette palette) {}

    private static final String PACKAGE = "cc.pe3epwithyou.trident.feature.doll.chroma.";
    private static boolean initialized;
    private static Object manager;
    private static Method fetched;
    private static Method fetch;
    private static Method allowsFetch;
    private static Object tridentSettings;
    private static Method displayName;
    private static Method colors;
    private static List<?> previous;
    private static List<Preset> presets = List.of();

    private TridentChromas() {}

    private static boolean connect() {
        if (initialized) return manager != null;
        initialized = true;
        if (!FabricLoader.getInstance().isModLoaded("trident")) return false;
        try {
            var api = Class.forName(PACKAGE + "ChromaManger");
            var chroma = Class.forName(PACKAGE + "Chroma");
            var settings = Class.forName("cc.pe3epwithyou.trident.config.Config$Global");
            tridentSettings = settings.getField("INSTANCE").get(null);
            allowsFetch = settings.getMethod("getCallToHome");
            fetched = api.getMethod("getFetchedChromas");
            fetch = api.getMethod("fetchChromas");
            displayName = chroma.getMethod("getDisplayName");
            colors = chroma.getMethod("getColors");
            manager = api.getField("INSTANCE").get(null);
            return true;
        } catch (ReflectiveOperationException | LinkageError error) {
            LoggerFactory.getLogger("Island Wardrobe").warn("Trident chroma presets unavailable", error);
            return false;
        }
    }

    static List<Preset> presets() {
        if (!connect()) return List.of();
        try {
            var list = (List<?>) fetched.invoke(manager);
            if (list == previous) return presets;
            var next = new ArrayList<Preset>();
            if (list != null) for (var item : list) {
                String label = (String) displayName.invoke(item);
                var palette = ChromaPalette.fromColors((List<?>) colors.invoke(item));
                if (palette != null && label != null && !label.isBlank()) next.add(new Preset(label, palette));
                if (next.size() >= 256) break;
            }
            previous = list;
            presets = List.copyOf(next);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            manager = null;
            LoggerFactory.getLogger("Island Wardrobe").warn("Could not read Trident chroma presets", error);
        }
        return presets;
    }

    static boolean request() {
        if (!connect()) return false;
        try {
            if (!Boolean.TRUE.equals(allowsFetch.invoke(tridentSettings))) return false;
            fetch.invoke(manager);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LoggerFactory.getLogger("Island Wardrobe").warn("Could not request Trident chroma presets", error);
            return false;
        }
    }
}
