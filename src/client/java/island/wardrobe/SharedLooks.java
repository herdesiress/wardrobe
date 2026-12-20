package island.wardrobe;

import com.google.gson.Gson;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class SharedLooks {
    private record Request(String scope, String player, Map<String, String> looks, String country) {}
    private record Response(Map<String, Map<String, String>> peers, Map<String, String> countries) {}
    private record Look(Identifier id, ItemStack standing, ItemStack crouching, CosmeticPlacement placement, ChromaPalette chroma) {}
    private static final Gson JSON = new Gson();
    private record PeerModels(int resources, Map<String, String> wire, Map<String, Look> looks) {}
    private static Map<UUID, PeerModels> peers = Map.of();
    private static Map<UUID, String> countries = Map.of();
    private static HttpClient http;
    private static int ticks;
    private static int generation;
    private static boolean inFlight;
    private static long expires;
    private static String status = "Sharing off";

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private Flow.Subscription subscription;

        @Override public CompletionStage<byte[]> getBody() { return body; }
        @Override public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            body.orTimeout(5, TimeUnit.SECONDS).whenComplete((result, error) -> {
                if (error != null) subscription.cancel();
            });
            subscription.request(1);
        }

        @Override public void onNext(List<ByteBuffer> input) {
            for (var buffer : input) {
                if (buffer.remaining() > 65_536 - bytes.size()) {
                    body.completeExceptionally(new IllegalArgumentException("Relay response too large"));
                    return;
                }
                byte[] next = new byte[buffer.remaining()];
                buffer.get(next);
                bytes.writeBytes(next);
            }
            subscription.request(1);
        }

        @Override public void onError(Throwable error) { body.completeExceptionally(error); }
        @Override public void onComplete() { body.complete(bytes.toByteArray()); }
    }

    private SharedLooks() {}

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(SharedLooks::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
    }

    static void loadRelayDefaults() {
        try (var resource = SharedLooks.class.getResourceAsStream("/island-wardrobe-relay.properties")) {
            if (resource == null) return;
            var defaults = new java.util.Properties();
            defaults.load(resource);
            var prefs = Wardrobe.preferences;
            String url = defaults.getProperty("url", "");
            if (prefs.relayUrl.isBlank() && validEndpoint(url)) prefs.relayUrl = url;
        } catch (java.io.IOException | IllegalArgumentException error) {
            org.slf4j.LoggerFactory.getLogger("Island Wardrobe").warn("Could not read default relay settings", error);
        }
    }

    static boolean validEndpoint(String value) {
        try {
            URI url = URI.create(value);
            return url.getHost() != null && url.getUserInfo() == null && url.getFragment() == null && url.getQuery() == null
                    && ("https".equalsIgnoreCase(url.getScheme()) || ("http".equalsIgnoreCase(url.getScheme())
                    && ("localhost".equals(url.getHost()) || "127.0.0.1".equals(url.getHost()) || "[::1]".equals(url.getHost()))));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static String status() {
        return status;
    }

    static void reset() {
        generation++;
        inFlight = false;
        ticks = 0;
        expires = 0;
        peers = Map.of();
        countries = Map.of();
        status = Wardrobe.preferences.shareLooks ? "Waiting for relay" : "Sharing off";
    }

    private static void tick(Minecraft client) {
        var prefs = Wardrobe.preferences;
        if (!prefs.shareLooks || client.player == null || client.getCurrentServer() == null) return;
        if ((!peers.isEmpty() || !countries.isEmpty()) && System.nanoTime() - expires >= 0) {
            peers = Map.of();
            countries = Map.of();
        }
        if (inFlight || --ticks > 0) return;
        ticks = 40;
        if (!validEndpoint(prefs.relayUrl) || !prefs.relayToken.matches("[A-Za-z0-9._~-]{16,128}")) {
            status = "Enter a relay address and access key";
            return;
        }
        var server = ServerAddress.parseString(client.getCurrentServer().ip);
        String scope = server.getHost().toLowerCase(java.util.Locale.ROOT) + ":" + server.getPort();
        var player = client.player.getUUID();
        var selected = new HashMap<String, String>();
        if (prefs.overrides) Wardrobe.sharedModels().forEach((slot, id) -> {
            var palette = Wardrobe.chroma(id);
            String tint = palette.equals(ChromaPalette.DEFAULT) ? "" : "|" + palette.serialize();
            selected.put(slot, id + "|" + Wardrobe.placement(id).serialize() + tint);
        });
        var request = HttpRequest.newBuilder(URI.create(prefs.relayUrl))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + prefs.relayToken)
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(new Request(scope, player.toString(), selected, prefs.sharedCountry))))
                .build();
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        }
        int epoch = generation;
        int revision = Wardrobe.resourceRevision;
        inFlight = true;
        http.sendAsync(request, ignored -> new BoundedBody()).whenCompleteAsync((reply, error) -> {
            Response decoded = null;
            if (reply != null && reply.statusCode() == 200) {
                try {
                    decoded = JSON.fromJson(new String(reply.body(), java.nio.charset.StandardCharsets.UTF_8), Response.class);
                } catch (RuntimeException ignored) {
                }
            }
            Response response = decoded;
            client.execute(() -> {
                if (epoch != generation) return;
                inFlight = false;
                if (response == null || response.peers() == null) {
                    status = "Relay unavailable";
                    return;
                }
                if (revision != Wardrobe.resourceRevision || client.player == null || !player.equals(client.player.getUUID())) return;
                accept(client, player, response.peers());
                var shared = new HashMap<UUID, String>();
                var connection = client.getConnection();
                if (connection != null && response.countries() != null && response.countries().size() <= 64) {
                    for (var info : connection.getListedOnlinePlayers()) {
                        UUID id = info.getProfile().id();
                        String code = CountryFlags.normalize(response.countries().get(id.toString()));
                        if (!code.isEmpty()) shared.put(id, code);
                    }
                }
                countries = Map.copyOf(shared);
                status = "Relay connected";
            });
        });
    }

    private static void accept(Minecraft client, UUID self, Map<String, Map<String, String>> entries) {
        expires = System.nanoTime() + Duration.ofSeconds(8).toNanos();
        if (client.level == null) {
            peers = Map.of();
            return;
        }
        var next = new HashMap<UUID, PeerModels>();
        int resources = Wardrobe.resourceRevision;
        for (var player : client.level.players()) {
            var playerId = player.getUUID();
            if (playerId.equals(self)) continue;
            var models = entries.get(playerId.toString());
            if (models == null || models.isEmpty() || models.size() > 16) continue;
            var previous = peers.get(playerId);
            if (previous != null && previous.resources() == resources && previous.wire().equals(models)) {
                next.put(playerId, previous);
                continue;
            }
            var looks = new HashMap<String, Look>();
            models.forEach((slot, value) -> {
                if (slot == null || value == null || value.length() > 240) return;
                String[] fields = value.split("\\|", 3);
                var id = Identifier.tryParse(fields[0]);
                if (id == null || !id.getNamespace().equals("mcc") || !id.getPath().startsWith(Wardrobe.PREFIX)
                        || !Wardrobe.slot(id.getPath()).equals(slot) || !Wardrobe.canEquip(id, slot)
                        || client.getResourceManager().getResource(id.withPath(path -> "items/" + path + ".json")).isEmpty()) return;
                var standing = Wardrobe.poseVariant(client, id, slot, false);
                var crouching = Wardrobe.poseVariant(client, id, slot, true);
                var placement = CosmeticPlacement.read(fields.length >= 2 ? fields[1] : null,
                        CosmeticPlacement.defaultFor(id));
                var palette = fields.length == 3 && Wardrobe.isWeaponSlot(slot) ? ChromaPalette.parse(fields[2]) : null;
                looks.put(slot, new Look(id, standing, crouching, placement,
                        palette == null ? ChromaPalette.DEFAULT : palette));
            });
            next.put(playerId, new PeerModels(resources, models, looks));
        }
        peers = next.isEmpty() ? Map.of() : next;
    }

    public static String country(UUID player) {
        var client = Minecraft.getInstance();
        if (!Wardrobe.preferences.shareLooks || !IslandTools.isIsland(client)) return "";
        if (client.player != null && client.player.getUUID().equals(player)) return Wardrobe.preferences.sharedCountry;
        return System.nanoTime() - expires < 0 ? countries.getOrDefault(player, "") : "";
    }

    public static Identifier model(Entity entity, String slot) {
        var look = look(entity, slot);
        return look == null ? null : look.id();
    }

    public static ItemStack stack(Entity entity, String slot, boolean crouching) {
        var look = look(entity, slot);
        return look == null ? ItemStack.EMPTY : crouching ? look.crouching() : look.standing();
    }

    public static ChromaPalette chroma(Entity entity, String slot) {
        var look = look(entity, slot);
        return look == null ? ChromaPalette.DEFAULT : look.chroma();
    }

    public static CosmeticPlacement placement(Entity entity, String slot) {
        var look = look(entity, slot);
        return look == null ? CosmeticPlacement.DEFAULT : look.placement();
    }

    public static boolean visible(Entity entity) {
        if (!(entity instanceof Player)) return false;
        var peer = peers.get(entity.getUUID());
        return peer != null && !peer.looks().isEmpty();
    }

    public static boolean hasPeers() {
        return !peers.isEmpty();
    }

    private static Look look(Entity entity, String slot) {
        if (!(entity instanceof Player)) return null;
        var peer = peers.get(entity.getUUID());
        return peer == null ? null : peer.looks().get(slot);
    }
}
