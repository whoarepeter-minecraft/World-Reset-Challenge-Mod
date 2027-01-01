package com.worldreset;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.stream.Stream;

public class WorldResetFiles {

    private static final String[] FOLDERS_TO_DELETE = new String[] {
        "region",
        "poi",
        "DIM-1/region",
        "DIM-1/poi",
        "DIM-1/data",
        "DIM1/region",
        "DIM1/poi",
        "DIM1/data"
    };

    private static final String[] DATA_FILES_TO_DELETE = new String[] {
        "raids.dat",
        "raids_nether.dat",
        "raids_end.dat",
        "idcounts.dat"
    };

    /**
     * Deletes generated terrain/entity/POI/raid/map files across Overworld, Nether, and End,
     * while preserving level.dat (same seed & rules), playerdata/, advancements/, stats/, and datapacks/.
     *
     * Patching level.dat and playerdata/*.dat on disk is best-effort because time, weather,
     * player dimension, spawn, bed spawn, and riding state are already reset in memory before disconnect.
     */
    public static void wipeWorldDimensions(Path worldDir, WorldResetConfig config) throws IOException {
        for (String relative : FOLDERS_TO_DELETE) {
            Path target = worldDir.resolve(relative);
            if (Files.exists(target)) {
                deleteRecursively(target);
            }
        }

        Path dataDir = worldDir.resolve("data");
        if (Files.isDirectory(dataDir)) {
            for (String fileName : DATA_FILES_TO_DELETE) {
                Path file = dataDir.resolve(fileName);
                Files.deleteIfExists(file);
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dataDir)) {
                for (Path entry : stream) {
                    String name = entry.getFileName().toString();
                    if ((name.startsWith("map_") && name.endsWith(".dat"))
                            || (name.startsWith("villages") && name.endsWith(".dat"))) {
                        Files.deleteIfExists(entry);
                    }
                }
            }
        }

        tryBestEffortNbtPatch(worldDir, config);
    }

    private static void tryBestEffortNbtPatch(Path worldDir, WorldResetConfig config) {
        Path levelDat = worldDir.resolve("level.dat");
        if (!Files.exists(levelDat) && !Files.exists(worldDir.resolve("level.dat_old"))) {
            return;
        }

        try {
            CompoundTag levelRoot = readLevelDatWithFallback(worldDir);
            if (levelRoot == null || !levelRoot.contains("Data", 10)) {
                return;
            }

            CompoundTag data = levelRoot.getCompound("Data");

            if (config.resetWorldTimeAndWeather) {
                data.putLong("Time", 0L);
                data.putLong("DayTime", 0L);
                data.putByte("raining", (byte) 0);
                data.putByte("thundering", (byte) 0);
                data.putInt("rainTime", 0);
                data.putInt("thunderTime", 0);
                data.putInt("clearWeatherTime", 0);
            }

            if (config.resetEndDragon) {
                data.remove("DragonFight");
            }

            int spawnX = data.getInt("SpawnX");
            int spawnY = Math.max(1, data.getInt("SpawnY"));
            int spawnZ = data.getInt("SpawnZ");

            if (config.teleportToSpawnOnReset && data.contains("Player", 10)) {
                resetPlayerLocationOnly(data.getCompound("Player"), spawnX, spawnY, spawnZ);
            }

            writeCompressedAtomically(levelDat, levelRoot);
            patchAllPlayerData(worldDir, config, spawnX, spawnY, spawnZ);
        } catch (Exception e) {
            WorldResetMod.LOGGER.warn("Skipping disk NBT patch (relying on in-memory reset instead): {}", e.getMessage());
        }
    }

    private static CompoundTag readLevelDatWithFallback(Path worldDir) throws IOException {
        Path levelDat = worldDir.resolve("level.dat");
        Path levelDatOld = worldDir.resolve("level.dat_old");
        IOException primaryError = null;

        if (Files.exists(levelDat)) {
            try {
                return readNbtAuto(levelDat);
            } catch (IOException e) {
                primaryError = e;
                WorldResetMod.LOGGER.warn("Failed to read {}: {}", levelDat, e.getMessage());
            }
        }

        if (Files.exists(levelDatOld)) {
            try {
                CompoundTag tag = readNbtAuto(levelDatOld);
                WorldResetMod.LOGGER.warn("Recovered world metadata from fallback {}", levelDatOld);
                return tag;
            } catch (IOException e) {
                WorldResetMod.LOGGER.warn("Failed to read fallback {}: {}", levelDatOld, e.getMessage());
                if (primaryError == null) {
                    primaryError = e;
                }
            }
        }

        if (primaryError != null) {
            throw primaryError;
        }
        return null;
    }

    /**
     * Reads a Minecraft NBT file supporting both GZIP-compressed (0x1F 0x8B)
     * and uncompressed compound NBT (0x0A), with clear diagnostics on failure.
     */
    static CompoundTag readNbtAuto(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        if (bytes.length < 2) {
            throw new EOFException("NBT file is empty or truncated (" + bytes.length + " bytes): " + file.getFileName());
        }

        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;

        if (b0 == 0x1F && b1 == 0x8B) {
            return NbtIo.readCompressed(new ByteArrayInputStream(bytes));
        }

        if (b0 == 0x0A) {
            WorldResetMod.LOGGER.info("Reading uncompressed NBT file: {}", file.getFileName());
            try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(bytes))) {
                return NbtIo.read(dis);
            }
        }

        StringBuilder hex = new StringBuilder();
        int preview = Math.min(bytes.length, 8);
        for (int i = 0; i < preview; i++) {
            if (i > 0) hex.append(' ');
            hex.append(String.format("%02X", bytes[i] & 0xFF));
        }
        throw new IOException("Invalid NBT header in " + file.getFileName()
                + " (" + bytes.length + " bytes, header: " + hex + ")");
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new RuntimeException("Failed to delete " + path, e);
                }
            });
        } catch (RuntimeException e) {
            if (e.getCause() instanceof IOException) {
                throw (IOException) e.getCause();
            }
            throw e;
        }
    }

    private static void patchAllPlayerData(Path worldDir, WorldResetConfig config, int spawnX, int spawnY, int spawnZ) throws IOException {
        if (!config.teleportToSpawnOnReset) {
            return;
        }

        Path playerDataDir = worldDir.resolve("playerdata");
        if (!Files.isDirectory(playerDataDir)) {
            return;
        }

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(playerDataDir, "*.dat")) {
            for (Path playerFile : stream) {
                try {
                    CompoundTag playerTag = readNbtAuto(playerFile);
                    resetPlayerLocationOnly(playerTag, spawnX, spawnY, spawnZ);
                    writeCompressedAtomically(playerFile, playerTag);
                } catch (Exception e) {
                    WorldResetMod.LOGGER.warn("Could not patch player data file {}", playerFile, e);
                }
            }
        }
    }

    /**
     * Only resets player location, dimension, bed spawn, vehicle, and immediate hazards (fire/velocity/fall/air).
     * Inventory, ender chest, XP, health, hunger, saturation, effects, abilities, recipes, and score are kept intact.
     */
    private static void resetPlayerLocationOnly(CompoundTag playerTag, int spawnX, int spawnY, int spawnZ) {
        playerTag.putString("Dimension", "minecraft:overworld");

        ListTag pos = new ListTag();
        pos.add(DoubleTag.of(spawnX + 0.5));
        pos.add(DoubleTag.of(spawnY));
        pos.add(DoubleTag.of(spawnZ + 0.5));
        playerTag.put("Pos", pos);

        ListTag motion = new ListTag();
        motion.add(DoubleTag.of(0.0));
        motion.add(DoubleTag.of(0.0));
        motion.add(DoubleTag.of(0.0));
        playerTag.put("Motion", motion);

        playerTag.putFloat("FallDistance", 0.0f);
        playerTag.putShort("Fire", (short) -20);
        playerTag.putShort("Air", (short) 300);

        playerTag.remove("SpawnX");
        playerTag.remove("SpawnY");
        playerTag.remove("SpawnZ");
        playerTag.remove("SpawnDimension");
        playerTag.remove("SpawnForced");
        playerTag.remove("SpawnAngle");
        playerTag.remove("RootVehicle");
    }

    private static void writeCompressedAtomically(Path target, CompoundTag tag) throws IOException {
        Path temp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        try (OutputStream out = Files.newOutputStream(temp)) {
            NbtIo.writeCompressed(tag, out);
        }
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
