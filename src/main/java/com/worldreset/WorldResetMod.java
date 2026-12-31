package com.worldreset;

import net.fabricmc.api.ModInitializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class WorldResetMod implements ModInitializer {
    public static final String MOD_ID = "worldreset";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public static WorldResetConfig CONFIG;

    @Override
    public void onInitialize() {
        CONFIG = WorldResetConfig.load();
        LOGGER.info("Timed World Reset loaded (interval: {} minutes)", CONFIG.intervalMinutes);
    }
}
