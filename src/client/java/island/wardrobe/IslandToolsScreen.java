package island.wardrobe;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class IslandToolsScreen extends Screen {
    private final Screen parent;
    private EditBox amount;
    private String input = "";
    private boolean reverse;
    private int x;
    private int y;

    IslandToolsScreen(Screen parent) {
        super(Component.literal("Island tools"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        x = (width - 230) / 2;
        y = (height - 153) / 2;
        amount = new EditBox(font, x + 8, y + 57, 136, 19, Component.literal("Coin amount"));
        amount.setMaxLength(16);
        amount.setFilter(value -> value.chars().allMatch(c -> c >= '0' && c <= '9'));
        amount.setHint(Component.literal("Coins"));
        amount.setValue(input);
        amount.setResponder(value -> input = value);
        addRenderableWidget(amount);
        setInitialFocus(amount);

        addRenderableWidget(Button.builder(Component.literal("Wardrobe"), ignored -> minecraft.setScreen(new WardrobeScreen()))
                .bounds(x + 8, y + 23, 70, 20).build());
        addRenderableWidget(Button.builder(Component.literal("HUD layout"),
                ignored -> island.wardrobe.hud.IslandHud.open(minecraft, this))
                .bounds(x + 82, y + 23, 66, 20).build());
        var ping = addRenderableWidget(Button.builder(Component.literal("Ping"), ignored -> {
            if (!IslandTools.isIsland(minecraft) || minecraft.getConnection() == null) return;
            minecraft.setScreen(null);
            minecraft.getConnection().sendCommand("ping");
        }).bounds(x + 152, y + 23, 70, 20).build());
        ping.active = IslandTools.isIsland(minecraft);

        addRenderableWidget(Button.builder(Component.literal(reverse ? "Desired net" : "Listing"), button -> {
            reverse = !reverse;
            button.setMessage(Component.literal(reverse ? "Desired net" : "Listing"));
        }).bounds(x + 150, y + 57, 72, 19).build());
        addRenderableWidget(Button.builder(Component.literal("Updates"), ignored -> minecraft.setScreen(new UpdateScreen(this, false)))
                .bounds(x + 8, y + 103, 66, 19).build());
        addRenderableWidget(Button.builder(Component.literal("Island QoL"),
                ignored -> minecraft.setScreen(new IslandConvenienceScreen(this)))
                .bounds(x + 152, y + 103, 70, 19).build());
        addRenderableWidget(Button.builder(Component.literal("Credits"), ignored -> minecraft.setScreen(new CreditsScreen(this)))
                .bounds(x + 80, y + 103, 66, 19).build());
        addRenderableWidget(Button.builder(Component.literal("Skin status"), ignored -> minecraft.setScreen(new WardrobeStatusScreen(this)))
                .bounds(x + 8, y + 126, 66, 19).build());
        addRenderableWidget(Button.builder(Component.literal("Activity"), ignored -> minecraft.setScreen(new IslandActivityScreen(this)))
                .bounds(x + 80, y + 126, 66, 19).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), ignored -> onClose())
                .bounds(x + 152, y + 126, 70, 19).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x9C000000);
        graphics.fill(x, y, x + 230, y + 153, 0xE1223044);
        graphics.drawCenteredString(font, title, width / 2, y + 8, 0xFFF0F0F0);
        graphics.drawString(font, "Exchange estimate (3% fee)", x + 8, y + 46, 0xFFD7E0ED);

        String result = "Enter a coin amount";
        if (!input.isEmpty()) {
            try {
                long value = Long.parseLong(input);
                if (value <= IslandTools.MAX_COINS) {
                    result = (reverse ? "List for " : "Receive ")
                            + IslandTools.coins(reverse ? IslandTools.minimumListing(value) : IslandTools.proceeds(value))
                            + " coins";
                } else {
                    result = "Amount too large";
                }
            } catch (NumberFormatException ignored) {
                result = "Amount too large";
            }
        }
        graphics.drawString(font, result, x + 8, y + 84, 0xFFFFFFFF);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
