package com.judamar.aqhelper.client.litematica;

import ch.endte.syncmatica.litematica.IIDContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** The only door to Syncmatica. Load it only when that mod is there. */
final class SyncmaticaBridge {
    private SyncmaticaBridge() {}

    static @Nullable UUID id(SchematicPlacement placement) {
        return (Object) placement instanceof IIDContainer shared ? shared.getServerId() : null;
    }
}
