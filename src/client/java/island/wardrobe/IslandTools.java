package island.wardrobe;

import com.mojang.brigadier.arguments.LongArgumentType;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

public final class IslandTools {
    static final long MAX_COINS = 9_000_000_000_000_000L;

    private static String lastAddress;
    private static boolean lastIsland;

    private IslandTools() {}

    public static boolean isIsland(Minecraft client) {
        var server = client.getCurrentServer();
        if (server == null) return false;
        if (!server.ip.equals(lastAddress)) {
            lastAddress = server.ip;
            String host = ServerAddress.parseString(lastAddress).getHost().toLowerCase(Locale.ROOT);
            lastIsland = host.equals("mccisland.net") || host.endsWith(".mccisland.net");
        }
        return lastIsland;
    }

    static long proceeds(long listing) {
        return listing * 97 / 100;
    }

    static long minimumListing(long target) {
        return (target * 100 + 96) / 97;
    }

    static String coins(long amount) {
        return String.format(Locale.ROOT, "%,d", amount);
    }

    static void register() {
        IslandConveniences.register();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> {
            dispatcher.register(ClientCommandManager.literal("islandtools").executes(context -> {
                var client = Minecraft.getInstance();
                client.execute(() -> client.setScreen(new IslandToolsScreen(null)));
                return 1;
            }));
            dispatcher.register(ClientCommandManager.literal("islandtax")
                    .then(ClientCommandManager.argument("listing", LongArgumentType.longArg(0, MAX_COINS))
                            .executes(context -> {
                                long price = LongArgumentType.getLong(context, "listing");
                                context.getSource().sendFeedback(Component.literal(
                                        "Estimated proceeds after the 3% fee: " + coins(proceeds(price)) + " coins"));
                                return 1;
                            }))
                    .then(ClientCommandManager.literal("receive")
                            .then(ClientCommandManager.argument("coins", LongArgumentType.longArg(0, MAX_COINS))
                                    .executes(context -> {
                                        long desired = LongArgumentType.getLong(context, "coins");
                                        context.getSource().sendFeedback(Component.literal(
                                                "Estimated listing price: " + coins(minimumListing(desired)) + " coins"));
                                        return 1;
                                    }))));
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof InventoryScreen) || !isIsland(client) || width < 320) return;
            int x = width - 77;
            int y = height - 24;
            var buttons = Screens.getButtons(screen);
            buttons.add(Button.builder(Component.literal("Island tools"),
                    ignored -> client.setScreen(new IslandToolsScreen(screen))).bounds(x, y, 72, 19).build());
        });
    }
}
