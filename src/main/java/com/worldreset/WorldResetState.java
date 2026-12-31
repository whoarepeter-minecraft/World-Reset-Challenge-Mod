package com.worldreset;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public class WorldResetState {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final String FILE_NAME = "worldreset_state.json";

    public int remainingTicks;
    public int resetCount;
    public boolean started;
    public boolean paused;
    public boolean pendingSpawnReset;
    public Set<String> teleportedPlayers = new HashSet<>();

    public static boolean exists(Path worldDir) {
        return Files.exists(worldDir.resolve(FILE_NAME));
    }

    public static WorldResetState load(Path worldDir, int defaultTicks) {
        Path statePath = worldDir.resolve(FILE_NAME);
        WorldResetState state = new WorldResetState();
        state.remainingTicks = defaultTicks;
        state.started = false;

        if (Files.exists(statePath)) {
            try (Reader reader = Files.newBufferedReader(statePath, StandardCharsets.UTF_8)) {
                WorldResetState loaded = GSON.fromJson(reader, WorldResetState.class);
                if (loaded != null) {
                    state = loaded;
                    if (state.teleportedPlayers == null) {
                        state.teleportedPlayers = new HashSet<>();
                    }
                    if (state.remainingTicks < 0) {
                        state.remainingTicks = defaultTicks;
                    }
                }
            } catch (Exception e) {
                WorldResetMod.LOGGER.error("Failed to load " + FILE_NAME + ", starting fresh timer", e);
                state = new WorldResetState();
                state.remainingTicks = defaultTicks;
            }
        }
        return state;
    }

    public void save(Path worldDir) {
        Path statePath = worldDir.resolve(FILE_NAME);
        try {
            if (Files.exists(worldDir)) {
                try (Writer writer = Files.newBufferedWriter(statePath, StandardCharsets.UTF_8)) {
                    GSON.toJson(this, writer);
                }
            }
        } catch (IOException e) {
            WorldResetMod.LOGGER.error("Failed to save " + FILE_NAME, e);
        }
    }
}
