package com.worldreset;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.SaveLevelScreen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;

import java.nio.file.Path;

public class WorldResetClient implements ClientModInitializer {
    private static PendingReset pendingReset;
    private static boolean disconnecting;

    @Override
    public void onInitializeClient() {
        WorldResetManager.singleplayerResetHandler = WorldResetClient::requestSingleplayerReset;
    }

    public static void requestSingleplayerReset(String levelName, Path worldDir) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (pendingReset != null || disconnecting) {
                return;
            }
            disconnecting = true;
            WorldResetMod.LOGGER.info("Disconnecting singleplayer world '{}' for reset...", levelName);

            try {
                Thread serverThread = client.getServer() != null ? client.getServer().getThread() : null;
                if (client.world != null) {
                    client.world.disconnect();
                }
                client.disconnect(new SaveLevelScreen(new LiteralText("Resetting world...")));
                client.openScreen(new WorldResetScreen("Resetting world...", "Keeping your inventory and progress"));
                pendingReset = new PendingReset(levelName, worldDir, serverThread);
            } catch (Exception e) {
                WorldResetMod.LOGGER.error("Error disconnecting for world reset", e);
                pendingReset = null;
            } finally {
                disconnecting = false;
            }
        });
    }

    public static void onClientTick(MinecraftClient client) {
        if (pendingReset == null) {
            return;
        }

        // Wait until the integrated server and its thread are completely stopped before touching world files.
        if (client.getServer() != null) {
            return;
        }
        if (pendingReset.serverThread != null && pendingReset.serverThread.isAlive()) {
            return;
        }

        pendingReset.ticksWaited++;
        if (pendingReset.ticksWaited < 2) {
            return;
        }

        try {
            WorldResetFiles.wipeWorldDimensions(pendingReset.worldDir, WorldResetMod.CONFIG);
            String levelName = pendingReset.levelName;
            pendingReset = null;

            WorldResetMod.LOGGER.info("World files wiped cleanly. Reopening '{}'...", levelName);
            client.openScreen(new SaveLevelScreen(new LiteralText("Reloading fresh world...")));
            client.startIntegratedServer(levelName);
        } catch (Exception e) {
            if (pendingReset.attempts < 25) {
                pendingReset.attempts++;
                // File handle may still be releasing on Windows; retry briefly.
                if (client.currentScreen instanceof WorldResetScreen) {
                    ((WorldResetScreen) client.currentScreen).setSubtitle(
                            "Waiting for world files to unlock... (" + pendingReset.attempts + ")");
                }
            } else {
                WorldResetMod.LOGGER.error("Failed to reset world after retries", e);
                String err = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                if (client.currentScreen instanceof WorldResetScreen) {
                    ((WorldResetScreen) client.currentScreen).setError("Reset failed: " + err);
                }
                pendingReset = null;
            }
        }
    }

    public static void renderHud(MatrixStack matrices) {
        if (!WorldResetManager.hudActive || !WorldResetMod.CONFIG.showHud || pendingReset != null) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden || client.options.debugEnabled) {
            return;
        }

        int ticksLeft = WorldResetManager.hudRemainingTicks;
        boolean paused = WorldResetManager.hudPaused;
        int secondsLeft = (int) Math.ceil(ticksLeft / 20.0);

        String timeText = WorldResetManager.formatTime(ticksLeft);
        String label = paused ? "Reset: " + timeText + " (PAUSED)" : "Reset in: " + timeText;

        int textColor;
        if (paused) {
            textColor = 0xFFFFAA00;
        } else if (secondsLeft <= 10) {
            boolean flash = (ticksLeft % 10) < 5;
            textColor = flash ? 0xFFFF5555 : 0xFFFFFFFF;
        } else if (secondsLeft <= 60) {
            textColor = 0xFFFFFF55;
        } else {
            textColor = 0xFFFFFFFF;
        }

        TextRenderer renderer = client.textRenderer;
        int textWidth = renderer.getWidth(label);
        int textHeight = renderer.fontHeight;
        int padX = 5;
        int padY = 3;
        int boxWidth = textWidth + padX * 2;
        int boxHeight = textHeight + padY * 2;

        int screenWidth = client.getWindow().getScaledWidth();
        int screenHeight = client.getWindow().getScaledHeight();
        int margin = 6;

        int x;
        int y;
        String pos = WorldResetMod.CONFIG.hudPosition;
        if ("TOP_RIGHT".equals(pos)) {
            x = screenWidth - boxWidth - margin;
            y = margin;
        } else if ("BOTTOM_LEFT".equals(pos)) {
            x = margin;
            y = screenHeight - boxHeight - margin;
        } else if ("BOTTOM_RIGHT".equals(pos)) {
            x = screenWidth - boxWidth - margin;
            y = screenHeight - boxHeight - margin;
        } else {
            x = margin;
            y = margin;
        }

        DrawableHelper.fill(matrices, x, y, x + boxWidth, y + boxHeight, 0x80000000);
        renderer.drawWithShadow(matrices, label, x + padX, y + padY, textColor);
    }

    private static class PendingReset {
        final String levelName;
        final Path worldDir;
        final Thread serverThread;
        int ticksWaited;
        int attempts;

        PendingReset(String levelName, Path worldDir, Thread serverThread) {
            this.levelName = levelName;
            this.worldDir = worldDir;
            this.serverThread = serverThread;
        }
    }
}
