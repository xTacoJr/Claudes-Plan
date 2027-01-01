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

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            var root = ClientCommands.literal("paytest");
            for (String amount : new String[] {"50K", "5M", "50M", "500M", "5B"}) {
                root.then(ClientCommands.literal(amount).executes(c -> {
                    queue.add(new Payment("Steve", amount));
                    return 1;
                }));
            }
            dispatcher.register(root);
        });
    }

    // 0 = under 1M, 1 = 1M+, 2 = 10M+, 3 = 100M+, 4 = 1B+
    private static int tier(String amount) {
        String s = amount.replace(",", "").toUpperCase();
        double multiplier = 1;
        int suffix = "KMBT".indexOf(s.charAt(s.length() - 1));
        if (suffix >= 0) {
            multiplier = Math.pow(1000, suffix + 1);
            s = s.substring(0, s.length() - 1);
        }
        double value;
        try {
            value = Double.parseDouble(s) * multiplier;
        } catch (NumberFormatException e) {
            return 0;
        }
        return value >= 1e9 ? 4 : value >= 1e8 ? 3 : value >= 1e7 ? 2 : value >= 1e6 ? 1 : 0;
    }

    private static void taco(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 2, y, x + 5, y + 3, 0xFF4CBB17);      // lettuce
        g.fill(x + 5, y - 1, x + 8, y + 3, 0xFFE03C31);  // tomato
        g.fill(x + 8, y, x + 11, y + 3, 0xFF4CBB17);
        g.fill(x + 11, y + 1, x + 13, y + 3, 0xFF8B4513); // meat
        g.fill(x + 1, y + 3, x + 14, y + 5, 0xFFF2B134);  // shell
        g.fill(x, y + 5, x + 15, y + 7, 0xFFF2B134);
        g.fill(x + 2, y + 7, x + 13, y + 9, 0xFFE09A1F);
        g.fill(x + 4, y + 9, x + 11, y + 10, 0xFFC98216);
    }

    private void draw(GuiGraphicsExtractor graphics) {
        long now = System.currentTimeMillis();
        if (current == null || now - start > 4000 + tier(current.amount()) * 1000L) {
            current = queue.poll();
            if (current == null) return;
            start = now;
            var sound = tier(current.amount()) >= 3
                    ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f));
        }

        int tier = tier(current.amount());
        long duration = 4000 + tier * 1000L;
        long t = now - start;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int[] rainbow = {0xFFFF4040, 0xFFFF9F1C, 0xFFFFE600, 0xFF40E060, 0xFF30B0FF, 0xFFB060FF};
        int color = rainbow[(int) (t / 100 % rainbow.length)];

        // Screen flash for 100M+
        if (tier >= 3 && t < 600) {
            int alpha = (int) (120 * (600 - t) / 600);
            graphics.fill(0, 0, width, height, (alpha << 24) | 0xFFD700);
        }

        // Flashing screen border for 1B+
        if (tier == 4) {
            graphics.fill(0, 0, width, 4, color);
            graphics.fill(0, height - 4, width, height, color);
            graphics.fill(0, 4, 4, height - 4, color);
            graphics.fill(width - 4, 4, width, height - 4, color);
        }

        // Taco rain: more and faster each tier
        int[] tacos = {10, 25, 50, 90, 160};
        for (int i = 0; i < tacos[tier]; i++) {
            int x = (i * 137) % width;
            int y = (int) (t * (0.07 + tier * 0.015 + (i % 7) * 0.012)) - 20 - (i * 29) % 200;
            taco(graphics, x, y);
        }

        float scale = 1f;
        if (t < 500) {
            float p = t / 500f - 1f;
            scale = 1f + p * p * (2.7f * p + 1.7f);
        } else if (t > duration - 300) {
            scale = (duration - t) / 300f;
        }
        scale = Math.max(0.01f, scale) * (1f + tier * 0.12f);
        if (tier >= 2) scale *= 1f + 0.015f * tier * (float) Math.sin(t / 90.0);

        int shake = tier >= 3 && t < 1200 ? (int) (Math.sin(t / 20.0) * tier) : 0;

        String[] titles = {"", "NICE!", "BIG PAYMENT!", "HUGE PAYMENT!", "JACKPOT!!!"};
        int[] borders = {0xFF55FF55, 0xFF30B0FF, 0xFFB060FF, 0xFFFFD700, color};
        Font font = Minecraft.getInstance().font;
        String line = current.name() + " paid you";
        String money = "$" + current.amount();
        int half = Math.max(Math.max(font.width(line), font.width(titles[tier])), font.width(money) * 2) / 2 + 16;

        graphics.pose().pushMatrix();
        graphics.pose().translate(width / 2 + shake, height / 4);
        graphics.pose().scale(scale, scale);
        graphics.fill(-half - 2, -28, half + 2, 28, borders[tier]);
        graphics.fill(-half, -26, half, 26, 0xF0101018);
        if (tier > 0) graphics.centeredText(font, titles[tier], 0, -39, color);
        graphics.centeredText(font, line, 0, -18, 0xFFFFFFFF);
        graphics.pose().scale(2f, 2f);
        graphics.centeredText(font, money, 0, 0, tier == 4 ? color : 0xFF55FF55);
        graphics.pose().popMatrix();
    }
}
