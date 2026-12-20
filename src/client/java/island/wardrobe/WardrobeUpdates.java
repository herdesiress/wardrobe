package island.wardrobe;

import com.google.gson.Gson;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import org.slf4j.LoggerFactory;

final class WardrobeUpdates {
    private static final String REPO = "herdesiress/wardrobe";
    private static final String API_PATH = "repos/" + REPO + "/releases/latest";
    static final String PAGE = "https://github.com/" + REPO + "/releases";
    private static final String CURRENT = FabricLoader.getInstance().getModContainer("island_wardrobe")
            .orElseThrow().getMetadata().getVersion().getFriendlyString();
    private static final Pattern VERSION = Pattern.compile("v?([0-9]{1,6})\\.([0-9]{1,6})\\.([0-9]{1,6})");
    private static final Pattern DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final Gson JSON = new Gson();
    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger("Wardrobe updates");

    private record GitHubRelease(String tag_name, boolean draft, boolean prerelease, List<Asset> assets) {}
    private record Asset(String name, String digest, long size) {}
    private record Available(String version, String tag, Asset asset, boolean privateDownload) {}

    private static long checkedAt;
    private static boolean checking;
    private static boolean installing;
    private static boolean startupCheckStarted;
    private static boolean pendingPrompt;
    private static boolean ignored;
    private static boolean staged;
    private static Boolean supportedInstall;
    private static Available available;
    private static String status = "Check GitHub for a newer build";

    private WardrobeUpdates() {}

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!(client.screen instanceof TitleScreen titleScreen) || client.getOverlay() != null
                    || Wardrobe.preferences.muteUpdates || ignored) return;
            if (!startupCheckStarted && canCheck()) {
                startupCheckStarted = true;
                check(client, true);
            }
            if (pendingPrompt) {
                pendingPrompt = false;
                client.setScreen(new UpdateScreen(titleScreen, true));
            }
        });
    }

    static void check(Minecraft client, boolean prompt) {
        if (!canCheck()) return;
        if (prompt && checkedAt != 0 && System.nanoTime() - checkedAt < TimeUnit.MINUTES.toNanos(5)) {
            pendingPrompt = available != null && !ignored && !Wardrobe.preferences.muteUpdates;
            return;
        }
        checking = true;
        status = "Checking GitHub releases…";
        CompletableFuture.supplyAsync(WardrobeUpdates::latest).whenComplete((update, error) -> client.execute(() -> {
            checking = false;
            if (error != null) {
                status = "GitHub release check unavailable. Try again or open Releases.";
                LOGGER.debug("GitHub release check failed", error);
                return;
            }
            checkedAt = System.nanoTime();
            available = update;
            status = update == null ? "Wardrobe " + CURRENT + " is up to date" : "Wardrobe " + update.version() + " is available";
            if (prompt && update != null && !ignored && !Wardrobe.preferences.muteUpdates) pendingPrompt = true;
        }));
    }

    private static Available latest() {
        try {
            String output = PublicReleaseDownloads.json(URI.create("https://api.github.com/" + API_PATH));
            boolean privateDownload = output == null;
            if (privateDownload) {
                output = run(List.of(executable("gh"), "api", API_PATH), 20, 256 * 1024);
            }
            var release = JSON.fromJson(output, GitHubRelease.class);
            if (release == null || release.draft() || release.prerelease() || !newer(release.tag_name(), CURRENT)
                    || release.assets() == null) return null;
            String version = release.tag_name().replaceFirst("^v", "");
            String expected = "island-wardrobe-tools-" + version + "+1.21.11.jar";
            for (var asset : release.assets()) {
                if (expected.equals(asset.name()) && asset.digest() != null && DIGEST.matcher(asset.digest()).matches()
                        && asset.size() > 0 && asset.size() <= 64 * 1024 * 1024) {
                    return new Available(version, release.tag_name(), asset, privateDownload);
                }
            }
            throw new IllegalStateException("The release has no compatible verified asset");
        } catch (IOException | InterruptedException error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("GitHub release check failed", error);
        }
    }

    static boolean newer(String candidate, String current) {
        if (candidate == null || current == null) return false;
        var next = VERSION.matcher(candidate);
        var installed = VERSION.matcher(current);
        if (!next.matches() || !installed.matches()) return false;
        for (int i = 1; i <= 3; i++) {
            int difference = Integer.compare(Integer.parseInt(next.group(i)), Integer.parseInt(installed.group(i)));
            if (difference != 0) return difference > 0;
        }
        return false;
    }

    static void install(Minecraft client) {
        if (!canInstall()) return;
        var release = available;
        boolean relaunch = Wardrobe.preferences.relaunchAfterUpdate && canRelaunch();
        installing = true;
        status = "Downloading and verifying " + release.version() + "…";
        CompletableFuture.supplyAsync(() -> applyRelease(release, relaunch)).whenComplete((relaunchQueued, error) -> client.execute(() -> {
            installing = false;
            if (error != null) {
                status = "Update failed. Use Open GitHub releases to download the jar manually.";
                LOGGER.warn("Could not install Wardrobe update", error);
                return;
            }
            staged = true;
            pendingPrompt = false;
            if (relaunchQueued) {
                status = "Update verified. Relaunching through OneClient…";
                client.stop();
            } else {
                status = "Update " + release.version() + " is ready. Restart Minecraft to use it.";
            }
        }));
    }

    private static boolean applyRelease(Available release, boolean relaunch) {
        Path directory = null;
        boolean handoff = false;
        try {
            directory = Files.createTempDirectory("island-wardrobe-update");
            Path jar = directory.resolve(release.asset().name());
            if (release.privateDownload()) {
                run(List.of(executable("gh"), "release", "download", release.tag(), "--repo", REPO,
                        "--pattern", release.asset().name(), "--dir", directory.toString()), 90, 32 * 1024);
            } else {
                var url = URI.create(PAGE + "/download/" + release.tag() + "/" + release.asset().name());
                PublicReleaseDownloads.download(url, jar, release.asset().size());
            }
            String checksum = release.asset().digest().substring("sha256:".length());
            if (!Files.isRegularFile(jar) || Files.size(jar) != release.asset().size()
                    || !PublicReleaseDownloads.sha256(jar).equals(checksum)) {
                throw new IOException("The downloaded jar differs from GitHub's release metadata");
            }
            try (var archive = new java.util.zip.ZipFile(jar.toFile())) {
                var entry = archive.getEntry("fabric.mod.json");
                if (entry == null || entry.getSize() > 64 * 1024) throw new IOException("Release manifest missing");
                try (var input = archive.getInputStream(entry)) {
                    var manifest = JSON.fromJson(new String(input.readNBytes(65_537), java.nio.charset.StandardCharsets.UTF_8),
                            com.google.gson.JsonObject.class);
                    if (!"island_wardrobe".equals(manifest.get("id").getAsString())
                            || !release.version().equals(manifest.get("version").getAsString())
                            || !"1.21.11".equals(manifest.getAsJsonObject("depends").get("minecraft").getAsString())) {
                        throw new IOException("The release jar has an unexpected mod ID, version, or Minecraft target");
                    }
                }
            }
            if (oneClientOnMac()) {
                Path installer = directory.resolve("update_oneclient.py");
                try (var resource = WardrobeUpdates.class.getResourceAsStream("/island_wardrobe/update_oneclient.py")) {
                    if (resource == null) throw new IOException("OneClient installer missing from the build");
                    Files.copy(resource, installer);
                }
                var command = new java.util.ArrayList<>(List.of(executable("python3"), installer.toString(),
                        jar.toString(), checksum));
                if (relaunch) command.add(Long.toString(ProcessHandle.current().pid()));
                handoff = "relaunch-queued".equals(run(command, 20, 32 * 1024).strip());
                return handoff;
            } else {
                Path current = directInstalledJar();
                if (current == null) throw new IOException("The launcher manages the installed jar");
                Path helper = directory.resolve("island/wardrobe/StandaloneUpdate.class");
                Files.createDirectories(helper.getParent());
                try (var resource = WardrobeUpdates.class.getResourceAsStream("/island/wardrobe/StandaloneUpdate.class")) {
                    if (resource == null) throw new IOException("Standalone installer missing from the build");
                    Files.copy(resource, helper);
                }
                boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
                Path java = Path.of(System.getProperty("java.home"), "bin", windows ? "javaw.exe" : "java");
                new ProcessBuilder(java.toString(), "-Xmx32m", "-cp", directory.toString(),
                        "island.wardrobe.StandaloneUpdate", Long.toString(ProcessHandle.current().pid()),
                        current.toString(), jar.toString(), PublicReleaseDownloads.sha256(current), checksum)
                        .redirectErrorStream(true).redirectOutput(directory.resolve("installer.log").toFile()).start();
                handoff = true;
                return false;
            }
        } catch (IOException | InterruptedException error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("Could not stage the verified release", error);
        } finally {
            if (directory != null && !handoff) {
                try (var files = Files.walk(directory)) {
                    for (var path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                } catch (IOException error) {
                    LOGGER.debug("Could not remove update staging files", error);
                }
            }
        }
    }

    static boolean canRelaunch() {
        return oneClientOnMac() && Files.exists(oneClientHome().resolve("ipc.sock"));
    }

    static boolean relaunchSettingEditable() {
        return !installing && !staged;
    }

    private static Path oneClientHome() {
        return Path.of(System.getProperty("user.home"), "Library", "Application Support", "Polyfrost", "OneClient");
    }

    private static boolean oneClientOnMac() {
        if (!System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("mac")) return false;
        Path home = oneClientHome();
        try {
            return originPath().toRealPath().startsWith(home.resolve("metadata/packages/mods"))
                    && Files.isRegularFile(home.resolve("user_data.db"));
        } catch (IOException error) {
            return false;
        }
    }

    private static Path originPath() {
        var origin = FabricLoader.getInstance().getModContainer("island_wardrobe").orElseThrow().getOrigin();
        if (origin.getKind() != net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH) return Path.of("");
        var paths = origin.getPaths();
        return paths.size() == 1 ? paths.getFirst().toAbsolutePath().normalize() : Path.of("");
    }

    private static Path directInstalledJar() {
        Path path = originPath();
        Path mods = FabricLoader.getInstance().getGameDir().resolve("mods").toAbsolutePath().normalize();
        return mods.equals(path.getParent()) && Files.isRegularFile(path) && !Files.isSymbolicLink(path)
                && path.toString().endsWith(".jar") ? path : null;
    }

    private static String executable(String command) {
        var path = System.getenv().getOrDefault("PATH", "");
        return java.util.stream.Stream.concat(Arrays.stream(path.split(java.io.File.pathSeparator)),
                        java.util.stream.Stream.of("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin"))
                .filter(folder -> !folder.isBlank()).map(folder -> Path.of(folder).resolve(command))
                .filter(file -> Files.isRegularFile(file) && Files.isExecutable(file)).findFirst()
                .map(Path::toString).orElseThrow(() -> new IllegalStateException(command + " is unavailable"));
    }

    private static String run(List<String> command, int timeout, int limit) throws IOException, InterruptedException {
        Path output = Files.createTempFile("wardrobe-update-command", ".log");
        Process process = null;
        try {
            var builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile());
            builder.environment().put("GH_PROMPT_DISABLED", "1");
            builder.environment().put("GH_PAGER", "cat");
            process = builder.start();
            process.getOutputStream().close();
            if (!process.waitFor(timeout, TimeUnit.SECONDS)) throw new IOException("Updater command timed out");
            if (process.exitValue() != 0 || Files.size(output) > limit) throw new IOException("Updater command failed");
            return Files.readString(output);
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            Files.deleteIfExists(output);
        }
    }

    static boolean canCheck() {
        return !checking && !installing && !staged;
    }

    static boolean canInstall() {
        if (available == null || checking || installing || staged) return false;
        if (supportedInstall == null) supportedInstall = oneClientOnMac() || directInstalledJar() != null;
        return supportedInstall;
    }

    static String status() {
        return status;
    }

    static void ignore() {
        ignored = true;
        pendingPrompt = false;
    }
}
