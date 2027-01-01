package popup;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PayPopup implements ClientModInitializer {
    // Anchored, so a player typing "Bob paid you $1B" in chat does not match.
    private static final Pattern PAID = Pattern.compile(
            "^(\\.?[A-Za-z0-9_]{3,16}) (?:has )?paid you \\$ ?([0-9][0-9,.]*[KMBTkmbt]?)\\.?$");
    private static final long DURATION = 4500;

    private record Payment(String name, String amount) {}
    private final ArrayDeque<Payment> queue = new ArrayDeque<>();
    private Payment current;
    private long start;

    @Override
    public void onInitializeClient() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = message.getString().replaceAll("\u00a7.", "").trim();
            Matcher m = PAID.matcher(text);
            if (m.matches()) queue.add(new Payment(m.group(1), m.group(2)));
        });

                HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("donutpaypopup", "popup"), (graphics, delta) -> draw(graphics));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(ClientCommands.literal("paytest").executes(c -> {
                    queue.add(new Payment("Steve", "2.5M"));
                    return 1;
                })));
    }

    private void draw(GuiGraphicsExtractor graphics) {
        long now = System.currentTimeMillis();
        if (current == null || now - start > DURATION) {
            current = queue.poll();
            if (current == null) return;
            start = now;
            Minecraft.getInstance().getSoundManager()
                    .play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0f));
        }

        long t = now - start;
        int cx = graphics.guiWidth() / 2;
        int cy = graphics.guiHeight() / 4;

        // Coin rain
        for (int i = 0; i < 60; i++) {
            int x = (i * 137) % graphics.guiWidth();
            int y = (int) (t * (0.08 + (i % 7) * 0.015)) - (i * 29) % 150;
            graphics.fill(x, y, x + 5, y + 7, 0xFFFFAA00);
            graphics.fill(x + 1, y + 1, x + 4, y + 6, 0xFFFFE655);
        }

        // Card bounces in, then shrinks away
        float scale = 1f;
        if (t < 500) {
            float p = t / 500f - 1f;
            scale = 1f + p * p * (2.7f * p + 1.7f);
        } else if (t > DURATION - 300) {
            scale = (DURATION - t) / 300f;
        }
        scale = Math.max(0.01f, scale);

        Font font = Minecraft.getInstance().font;
        String line = current.name() + " paid you";
        String money = "$" + current.amount();
        int half = Math.max(font.width(line), font.width(money) * 2) / 2 + 16;
        int glow = (t / 200) % 2 == 0 ? 0xFFFFD700 : 0xFF55FF55;

        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, cy);
        graphics.pose().scale(scale, scale);
        graphics.fill(-half - 2, -28, half + 2, 28, glow);
        graphics.fill(-half, -26, half, 26, 0xF0101018);
        graphics.centeredText(font, line, 0, -18, 0xFFFFFFFF);
        graphics.pose().scale(2f, 2f);
        graphics.centeredText(font, money, 0, 0, 0xFF55FF55);
        graphics.pose().popMatrix();
    }
}
