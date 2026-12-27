package com.judamar.aqhelper.client;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.storage.Options;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** The options of this instance. Client thread only. */
public final class ClientOptions {
    private ClientOptions() {}

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aqhelper/options.json");
    private static Options options = Options.load(FILE);

    public static Options get() {
        return options;
    }

    public static void set(Options next) {
        options = next;
        try {
            next.save(FILE);
        } catch (IOException e) {
            AqHelperMod.LOGGER.warn("AQ-Helper: could not save the options", e);
        }
    }
}
