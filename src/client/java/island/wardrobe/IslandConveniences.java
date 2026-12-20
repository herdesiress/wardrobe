package island.wardrobe;

import com.mojang.brigadier.tree.ArgumentCommandNode;
import island.wardrobe.hud.IslandHud;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import java.util.Map;
import net.minecraft.sounds.SoundEvents;

public final class IslandConveniences {
    public enum Feature {
        CHAT_CHANNELS("Chat channel buttons", "Switch between channels the server exposes."),
        CONFIRM_DISCONNECT("Confirm match disconnect", "Confirm before leaving an Island game from the pause menu."),
        QUEUE_CHIME("Background match chime", "Play a sound when your client enters an Island game in the background."),
        QUICK_JOIN("Title screen quick join", "Show a Join Island button on the Minecraft title screen."),
        TAB_PING("Numeric tab ping", "Show the latency reported by Island in the tab list."),
        REDUCE_HOTBAR_MOTION("Reduce hotbar flashing", "Use steady icons for Island menus and disable the hotbar item pop.");

        final String label;
        final String description;

        Feature(String label, String description) {
            this.label = label;
            this.description = description;
        }
    }

    private static final Map<String, String> STEADY_ICONS = Map.of(
            "island_interface/fishing/anglr_panel_glow", "island_interface/fishing/anglr_panel",
            "island_interface/misc/pocket_glow", "island_interface/misc/pocket",
            "island_interface/navigator/island_glow", "island_interface/navigator/island",
            "island_interface/personal_menu/icon_glow", "island_interface/personal_menu/icon",
            "island_interface/quest_log/icon_glow", "island_interface/quest_log/icon");
    private static boolean wasInGame;

    private IslandConveniences() {}

    public static boolean enabled(Feature feature) {
        return Wardrobe.preferences.conveniences.contains(feature);
    }

    public static ItemStack steadyHotbarIcon(net.minecraft.client.Minecraft client, ItemStack stack) {
        if (!enabled(Feature.REDUCE_HOTBAR_MOTION) || !LocalLookContext.renderingHotbarStack(stack)
                || !IslandTools.isIsland(client)) return stack;
        var model = stack.get(DataComponents.ITEM_MODEL);
        var steady = steadyIcon(model);
        if (steady == null || client.getResourceManager().getResource(
                steady.withPath(path -> "items/" + path + ".json")).isEmpty()) return stack;
        var visual = stack.copy();
        visual.set(DataComponents.ITEM_MODEL, steady);
        return visual;
    }

    static Identifier steadyIcon(Identifier model) {
        if (model == null || !model.getNamespace().equals("mcc")) return null;
        var path = STEADY_ICONS.get(model.getPath());
        return path == null ? null : model.withPath(path);
    }

    static void register() {
        ChatTranslation.register();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof TitleScreen && enabled(Feature.QUICK_JOIN)) {
                Screens.getButtons(screen).add(Button.builder(Component.literal("Join Island"), ignored -> {
                    String address = "mccisland.net";
                    var server = new ServerData("MCC Island", address, ServerData.Type.OTHER);
                    ConnectScreen.startConnecting(screen, client, ServerAddress.parseString(address), server, false, null);
                }).bounds(8, 8, 78, 20).build());
            }
            if (!(screen instanceof ChatScreen) || !IslandTools.isIsland(client)) return;
            Screens.getButtons(screen).add(Button.builder(Component.literal(ChatTranslation.buttonLabel()), ignored ->
                    client.setScreen(new ChatTranslationScreen(screen))).bounds(width - 91, 6, 83, 18).build());
            if (!enabled(Feature.CHAT_CHANNELS)) return;
            var connection = client.getConnection();
            if (connection == null) return;
            var chat = connection.getCommands().getRoot().getChild("chat");
            if (chat == null) return;
            var buttons = Screens.getButtons(screen);
            int x = width - 58;
            int y = height - 56;
            boolean takesChannel = chat.getChildren().stream().anyMatch(node -> node instanceof ArgumentCommandNode<?, ?>);
            for (String channel : new String[]{"local", "party", "team", "plobby"}) {
                boolean fallback = takesChannel && switch (channel) {
                    case "local", "party" -> true;
                    case "team" -> IslandHud.inIslandGame();
                    default -> false;
                };
                if (chat.getChild(channel) == null && !fallback) continue;
                buttons.add(Button.builder(Component.literal(WardrobeScreen.titleCase(channel)), ignored -> {
                    if (client.getConnection() == connection && IslandTools.isIsland(client)) {
                        connection.sendCommand("chat " + channel);
                    }
                }).bounds(x, y, 50, 18).build());
                y -= 20;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean inGame = IslandHud.inIslandGame() && client.player != null;
            if (inGame && !wasInGame && !client.isWindowActive() && enabled(Feature.QUEUE_CHIME)) {
                client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.0F));
            }
            wasInGame = inGame;
        });
    }
}
