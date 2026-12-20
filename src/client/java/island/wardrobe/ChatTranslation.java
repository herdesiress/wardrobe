package island.wardrobe;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

final class ChatTranslation {
    private static final String API = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&dt=t";
    private static final Pattern SERVER_CHAT = Pattern.compile("(?:<([A-Za-z0-9_]{1,16})> |(?:^|\\s)([A-Za-z0-9_]{1,16})(?:: | » | > ))(.+)$");
    private static final Map<String, String> cache = new LinkedHashMap<>(32, 0.75F, true);
    private static int incomingRequests;
    private static boolean sending;
    private static boolean delivering;
    private static long lastIncomingError;

    private ChatTranslation() {}

    static void register() {
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, parameters, time) -> {
            if (signed != null && sender != null) incoming(sender.name(), signed.signedContent());
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            var client = Minecraft.getInstance();
            if (overlay || Wardrobe.preferences.incomingLanguage.isEmpty() || !IslandTools.isIsland(client)
                    || client.getConnection() == null) return;
            String plain = net.minecraft.ChatFormatting.stripFormatting(message.getString());
            var match = SERVER_CHAT.matcher(plain);
            if (!match.find()) return;
            String name = match.group(1) == null ? match.group(2) : match.group(1);
            var player = client.getConnection().getPlayerInfo(name);
            if (player != null) incoming(player.getProfile().name(), match.group(3));
        });
        ClientSendMessageEvents.ALLOW_CHAT.register(ChatTranslation::outgoing);
    }

    static String language(String value) {
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        if (normalized.equals("zh-cn")) return "zh-CN";
        if (normalized.equals("zh-tw")) return "zh-TW";
        return normalized.matches("[a-z]{2,3}") ? normalized : "";
    }

    static String buttonLabel() {
        var preferences = Wardrobe.preferences;
        return preferences.incomingLanguage.isEmpty() && preferences.outgoingLanguage.isEmpty() ? "Translate"
                : "Translate ✓";
    }

    private static void incoming(String name, String message) {
        var client = Minecraft.getInstance();
        var connection = client.getConnection();
        String target = Wardrobe.preferences.incomingLanguage;
        if (connection == null || client.player == null || target.isEmpty() || incomingRequests >= 3
                || !IslandTools.isIsland(client) || client.player.getGameProfile().name().equalsIgnoreCase(name)
                || !validMessage(message)) return;
        incomingRequests++;
        translate(client, message, target).whenComplete((translated, error) -> client.execute(() -> {
            incomingRequests--;
            if (client.getConnection() != connection || !target.equals(Wardrobe.preferences.incomingLanguage)) return;
            if (error != null) {
                long now = System.nanoTime();
                if (lastIncomingError == 0 || now - lastIncomingError > 60_000_000_000L) {
                    lastIncomingError = now;
                    notice(client, "Incoming translation unavailable.", "");
                }
                return;
            }
            if (!translated.equalsIgnoreCase(message.strip())) {
                client.gui.getChat().addMessage(Component.literal(name + " · " + target + "  " + translated));
            }
        }));
    }

    private static boolean outgoing(String message) {
        var client = Minecraft.getInstance();
        var connection = client.getConnection();
        String target = Wardrobe.preferences.outgoingLanguage;
        if (delivering || target.isEmpty() || connection == null || !IslandTools.isIsland(client)
                || !validMessage(message) || message.startsWith("/")) return true;
        if (sending) {
            notice(client, "Wait for the previous translation. Click to copy this message.", message);
            return false;
        }
        sending = true;
        translate(client, message, target).whenComplete((translated, error) -> client.execute(() -> {
            sending = false;
            if (client.getConnection() != connection || !target.equals(Wardrobe.preferences.outgoingLanguage)) return;
            if (error != null || !validMessage(translated) || translated.startsWith("/")) {
                notice(client, "Translation could not be sent. Click to copy the original.", message);
                return;
            }
            delivering = true;
            try {
                connection.sendChat(translated);
            } finally {
                delivering = false;
            }
        }));
        return false;
    }

    private static void notice(Minecraft client, String text, String original) {
        var message = Component.literal(text);
        if (!original.isEmpty()) {
            message.withStyle(style -> style.withClickEvent(new ClickEvent.CopyToClipboard(original)));
        }
        client.gui.getChat().addMessage(message);
    }

    static boolean validMessage(String message) {
        return message != null && !message.isBlank() && message.length() <= 256
                && message.codePoints().noneMatch(Character::isISOControl);
    }

    private static CompletableFuture<String> translate(Minecraft client, String message, String target) {
        String key = target + "\0" + message;
        String cached = cache.get(key);
        if (cached != null) return CompletableFuture.completedFuture(cached);
        return CompletableFuture.supplyAsync(() -> request(message, target)).thenApplyAsync(translated -> {
            cache.put(key, translated);
            if (cache.size() > 80) cache.remove(cache.keySet().iterator().next());
            return translated;
        }, client::execute);
    }

    private static String request(String message, String target) {
        try {
            var url = URI.create(API + "&tl=" + target + "&q=" + URLEncoder.encode(message, StandardCharsets.UTF_8));
            var connection = (javax.net.ssl.HttpsURLConnection) url.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3500);
            try {
                if (connection.getResponseCode() != 200) throw new IllegalStateException("Translation unavailable");
                try (var body = connection.getInputStream()) {
                    byte[] data = body.readNBytes(16_385);
                    if (data.length > 16_384) throw new IllegalStateException("Translation response too large");
                    return parse(new String(data, StandardCharsets.UTF_8));
                }
            } finally {
                connection.disconnect();
            }
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Translation unavailable", error);
        }
    }

    static String parse(String data) {
        JsonArray chunks = JsonParser.parseString(data).getAsJsonArray().get(0).getAsJsonArray();
        var translated = new StringBuilder();
        for (var chunk : chunks) {
            if (!chunk.isJsonArray() || chunk.getAsJsonArray().isEmpty() || chunk.getAsJsonArray().get(0).isJsonNull()) continue;
            translated.append(chunk.getAsJsonArray().get(0).getAsString());
        }
        String text = translated.toString().strip();
        if (!validMessage(text)) throw new IllegalStateException("Invalid translation");
        return text;
    }
}
