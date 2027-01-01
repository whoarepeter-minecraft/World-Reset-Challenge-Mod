package com.worldreset;

import com.worldreset.mixin.MinecraftServerAccessor;
import net.minecraft.network.MessageType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.level.ServerWorldProperties;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

public class WorldResetManager {
    private static MinecraftServer activeServer;
    private static Path activeWorldDir;
    private static WorldResetState state;
    private static boolean resetting;
    private static boolean pendingDedicatedWipe;
    private static int autosaveCounter;
    private static int lastWarnedSecond = -1;

    private static final Map<UUID, Integer> protectedPlayers = new HashMap<>();

    // Hook set by client entrypoint so server code never directly references client classes.
    public static BiConsumer<String, Path> singleplayerResetHandler;

    // Shared snapshots read by the client HUD overlay.
    public static volatile int hudRemainingTicks = 0;
    public static volatile boolean hudPaused = false;
    public static volatile int hudResetCount = 0;
    public static volatile boolean hudActive = false;

    public static void onServerTick(MinecraftServer server) {
        if (activeServer != server) {
            attachServer(server);
        }

        if (resetting || state == null) {
            return;
        }

        tickProtectedPlayers();
        handlePendingSpawnTeleports(server);

        if (!state.started) {
            hudActive = false;
            return;
        }

        if (!state.paused && !server.getPlayerManager().getPlayerList().isEmpty()) {
            state.remainingTicks--;

            int secondsLeft = Math.max(0, (int) Math.ceil(state.remainingTicks / 20.0));
            if (state.remainingTicks > 0 && secondsLeft != lastWarnedSecond
                    && WorldResetMod.CONFIG.warnAtSeconds.contains(secondsLeft)) {
                lastWarnedSecond = secondsLeft;
                sendCountdownWarning(server, secondsLeft);
            }

            if (state.remainingTicks <= 0) {
                triggerReset(server);
                return;
            }
        }

        autosaveCounter++;
        if (autosaveCounter >= 200) {
            autosaveCounter = 0;
            state.save(activeWorldDir);
        }

        updateHudSnapshot();
    }

    private static void attachServer(MinecraftServer server) {
        activeServer = server;
        activeWorldDir = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
        resetting = false;
        pendingDedicatedWipe = false;
        autosaveCounter = 0;
        lastWarnedSecond = -1;
        protectedPlayers.clear();

        state = WorldResetState.load(activeWorldDir, WorldResetMod.CONFIG.getIntervalTicks());
        updateHudSnapshot();
        if (state.started) {
            WorldResetMod.LOGGER.info("World reset timer resumed for {} ({}s remaining, resets: {})",
                    activeWorldDir.getFileName(), state.remainingTicks / 20, state.resetCount);
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        if (activeServer == server && state != null && activeWorldDir != null && shouldPersistState()) {
            state.save(activeWorldDir);
        }
        if (activeServer == server && pendingDedicatedWipe && activeWorldDir != null) {
            pendingDedicatedWipe = false;
            final Path dirToWipe = activeWorldDir;
            final WorldResetConfig cfg = WorldResetMod.CONFIG;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    Thread.sleep(500L);
                    WorldResetFiles.wipeWorldDimensions(dirToWipe, cfg);
                    WorldResetMod.LOGGER.info("Dedicated server world reset complete for {}", dirToWipe);
                } catch (Exception e) {
                    WorldResetMod.LOGGER.error("Failed to wipe dedicated server world {}", dirToWipe, e);
                }
            }, "WorldReset-DedicatedWipe"));
        }
        if (activeServer == server) {
            activeServer = null;
            hudActive = false;
            protectedPlayers.clear();
        }
    }

    private static boolean shouldPersistState() {
        return state.started || state.resetCount > 0 || state.pendingSpawnReset
                || WorldResetState.exists(activeWorldDir);
    }

    private static void tickProtectedPlayers() {
        if (protectedPlayers.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Integer>> it = protectedPlayers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            int next = entry.getValue() - 1;
            if (next <= 0) {
                it.remove();
            } else {
                entry.setValue(next);
            }
        }
    }

    public static boolean isPlayerProtected(UUID uuid) {
        return protectedPlayers.containsKey(uuid);
    }

    private static void handlePendingSpawnTeleports(MinecraftServer server) {
        if (!state.pendingSpawnReset || !WorldResetMod.CONFIG.teleportToSpawnOnReset) {
            return;
        }
        ServerWorld overworld = server.getOverworld();
        if (overworld == null) {
            return;
        }

        boolean teleportedAny = false;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!player.isAlive()) {
                continue;
            }
            String key = player.getUuidAsString();
            if (!state.teleportedPlayers.contains(key)) {
                BlockPos spawn = overworld.getSpawnPos();
                overworld.getChunk(spawn);
                int safeY = overworld.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
                if (safeY < 2) {
                    safeY = Math.max(64, spawn.getY());
                }

                player.teleport(overworld, spawn.getX() + 0.5, safeY, spawn.getZ() + 0.5, player.yaw, player.pitch);
                player.setVelocity(0.0, 0.0, 0.0);
                player.velocityModified = true;
                player.fallDistance = 0.0f;
                player.setFireTicks(0);
                player.setAir(player.getMaxAir());

                if (WorldResetMod.CONFIG.postResetInvulnerabilityTicks > 0) {
                    protectedPlayers.put(player.getUuid(), WorldResetMod.CONFIG.postResetInvulnerabilityTicks);
                }

                state.teleportedPlayers.add(key);
                teleportedAny = true;

                if (WorldResetMod.CONFIG.broadcastMessages) {
                    player.sendMessage(
                            new LiteralText("World reset #" + state.resetCount
                                    + " complete! Your inventory and progress were kept.")
                                    .formatted(Formatting.GREEN),
                            false
                    );
                }
            }
        }

        if (teleportedAny) {
            state.save(activeWorldDir);
        }
    }

    public static void triggerReset(MinecraftServer server) {
        if (resetting) {
            return;
        }
        resetting = true;
        hudActive = false;

        if (state == null) {
            attachServer(server);
        }

        if (WorldResetMod.CONFIG.broadcastMessages) {
            broadcast(server, new LiteralText("Resetting world! Your inventory and progress are kept.")
                    .formatted(Formatting.GOLD, Formatting.BOLD));
        }

        state.resetCount++;
        state.remainingTicks = WorldResetMod.CONFIG.getIntervalTicks();
        state.pendingSpawnReset = true;
        state.teleportedPlayers.clear();
        state.save(activeWorldDir);

        // Apply world & player resets in memory before disconnecting so Minecraft saves clean state
        // even if level.dat uses a non-standard/external format on disk.
        applyInMemoryPreReset(server);

        // Flush player data, advancements, and stats before disconnecting.
        server.getPlayerManager().saveAllPlayerData();

        if (!server.isDedicated() && singleplayerResetHandler != null) {
            String levelName = ((MinecraftServerAccessor) server).worldreset$getSession().getDirectoryName();
            singleplayerResetHandler.accept(levelName, activeWorldDir);
        } else {
            pendingDedicatedWipe = true;
            Text kickMsg = new LiteralText("World is resetting (same seed, inventory kept). Please rejoin in a few seconds!");
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList().toArray(new ServerPlayerEntity[0])) {
                player.networkHandler.disconnect(kickMsg);
            }
            server.stop(false);
        }
    }

    private static void applyInMemoryPreReset(MinecraftServer server) {
        ServerWorld overworld = server.getOverworld();
        if (overworld == null) {
            return;
        }

        if (WorldResetMod.CONFIG.resetWorldTimeAndWeather) {
            ServerWorldProperties props = server.getSaveProperties().getMainWorldProperties();
            props.setTime(0L);
            props.setTimeOfDay(0L);
            props.setClearWeatherTime(0);
            props.setRainTime(0);
            props.setThunderTime(0);
            props.setRaining(false);
            props.setThundering(false);
        }

        if (WorldResetMod.CONFIG.teleportToSpawnOnReset) {
            BlockPos spawn = overworld.getSpawnPos();
            overworld.getChunk(spawn);
            int safeY = Math.max(2, overworld.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ()));
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (!player.isAlive()) {
                    continue;
                }
                player.stopRiding();
                player.setSpawnPoint(World.OVERWORLD, null, false, false);
                player.teleport(overworld, spawn.getX() + 0.5, safeY, spawn.getZ() + 0.5, player.yaw, player.pitch);
                player.setVelocity(0.0, 0.0, 0.0);
                player.velocityModified = true;
                player.fallDistance = 0.0f;
                player.setFireTicks(0);
                player.setAir(player.getMaxAir());
            }
        }
    }

    private static void sendCountdownWarning(MinecraftServer server, int secondsLeft) {
        if (WorldResetMod.CONFIG.broadcastMessages) {
            Formatting color = secondsLeft <= 3 ? Formatting.RED : (secondsLeft <= 10 ? Formatting.GOLD : Formatting.YELLOW);
            String label = secondsLeft == 1 ? "1 second" : secondsLeft + " seconds";
            broadcast(server, new LiteralText("World resetting in " + label + "!").formatted(color));
        }

        if (WorldResetMod.CONFIG.playWarningSounds) {
            float pitch = secondsLeft <= 3 ? 1.4f : 1.0f;
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.7f, pitch);
            }
        }
    }

    private static void broadcast(MinecraftServer server, Text text) {
        server.getPlayerManager().broadcastChatMessage(text, MessageType.SYSTEM, Util.NIL_UUID);
    }

    private static void updateHudSnapshot() {
        if (state == null || !state.started) {
            hudActive = false;
            return;
        }
        hudRemainingTicks = Math.max(0, state.remainingTicks);
        hudPaused = state.paused;
        hudResetCount = state.resetCount;
        hudActive = true;
    }

    public static WorldResetState getState() {
        return state;
    }

    public static Path getActiveWorldDir() {
        return activeWorldDir;
    }

    public static void startTimer() {
        if (state != null) {
            if (state.remainingTicks <= 0) {
                state.remainingTicks = WorldResetMod.CONFIG.getIntervalTicks();
            }
            state.started = true;
            state.paused = false;
            lastWarnedSecond = -1;
            state.save(activeWorldDir);
            updateHudSnapshot();
        }
    }

    public static void stopTimer() {
        if (state != null) {
            state.started = false;
            state.paused = false;
            state.remainingTicks = WorldResetMod.CONFIG.getIntervalTicks();
            lastWarnedSecond = -1;
            state.save(activeWorldDir);
            updateHudSnapshot();
        }
    }

    public static void setIntervalMinutes(double minutes) {
        WorldResetMod.CONFIG.intervalMinutes = minutes;
        WorldResetMod.CONFIG.sanitize();
        WorldResetMod.CONFIG.save();
        if (state != null) {
            int newIntervalTicks = WorldResetMod.CONFIG.getIntervalTicks();
            if (!state.started) {
                state.remainingTicks = newIntervalTicks;
            } else {
                state.remainingTicks = Math.min(state.remainingTicks, newIntervalTicks);
                state.save(activeWorldDir);
            }
            lastWarnedSecond = -1;
            updateHudSnapshot();
        }
    }

    public static void setRemainingSeconds(int seconds) {
        if (state != null) {
            state.remainingTicks = Math.max(20, seconds * 20);
            lastWarnedSecond = -1;
            state.save(activeWorldDir);
            updateHudSnapshot();
        }
    }

    public static void setPaused(boolean paused) {
        if (state != null) {
            state.paused = paused;
            state.save(activeWorldDir);
            updateHudSnapshot();
        }
    }

    public static String formatTime(int ticks) {
        int totalSeconds = Math.max(0, (int) Math.ceil(ticks / 20.0));
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }
}
