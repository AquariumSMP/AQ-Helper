package com.judamar.aqhelper;

import com.judamar.aqhelper.server.AqServer;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AqHelperMod implements ModInitializer {
    public static final String MOD_ID = "aqhelper";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        AqServer.init();
        LOGGER.info("AQ-Helper loaded");
    }
}
