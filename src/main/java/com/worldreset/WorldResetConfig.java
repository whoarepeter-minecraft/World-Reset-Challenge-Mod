package com.worldreset;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

public class WorldResetConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("worldreset.json");

    public double intervalMinutes = 10.0;
    public boolean showHud = true;
    public String hudPosition = "TOP_LEFT";
    public List<Integer> warnAtSeconds = Arrays.asList(60, 10, 3, 2, 1);
    public boolean playWarningSounds = true;
    public boolean resetWorldTimeAndWeather = true;
    public boolean resetEndDragon = true;
    public boolean teleportToSpawnOnReset = true;
    public int postResetInvulnerabilityTicks = 60;
    public boolean broadcastMessages = true;

    public int getIntervalTicks() {
        return Math.max(20, (int) Math.round(intervalMinutes * 60.0 * 20.0));
    }

    public static WorldResetConfig load() {
        WorldResetConfig config = new WorldResetConfig();
        if (Files.exists(CONFIG_PATH)) {
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH, StandardCharsets.UTF_8)) {
                WorldResetConfig loaded = GSON.fromJson(reader, WorldResetConfig.class);
                if (loaded != null) {
                    config = loaded;
                }
            } catch (Exception e) {
                WorldResetMod.LOGGER.error("Failed to load worldreset.json, using defaults", e);
            }
        }
        config.sanitize();
        config.save();
        return config;
    }

    public void sanitize() {
        if (Double.isNaN(intervalMinutes) || Double.isInfinite(intervalMinutes) || intervalMinutes < 0.05) {
            intervalMinutes = 10.0;
        }
        if (hudPosition == null || hudPosition.trim().isEmpty()) {
            hudPosition = "TOP_LEFT";
        } else {
            hudPosition = hudPosition.trim().toUpperCase();
        }
        if (warnAtSeconds == null) {
            warnAtSeconds = Arrays.asList(60, 10, 3, 2, 1);
        }
        if (postResetInvulnerabilityTicks < 0) {
            postResetInvulnerabilityTicks = 0;
        }
    }

    public void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            WorldResetMod.LOGGER.error("Failed to save worldreset.json", e);
        }
    }
}
