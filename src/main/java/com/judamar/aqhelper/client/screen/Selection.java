package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.ZonePackets;
import java.util.List;
import net.minecraft.text.Text;

/** The Litematica selection and the line that describes it, or says what is wrong. */
record Selection(List<Box> boxes, Text line) {
    /** Read once: the selection cannot change while a screen is open. */
    static Selection read() {
        if (!LitematicaBridge.available()) {
            return new Selection(List.of(), Text.translatable(Msg.NEEDS_LITEMATICA));
        }
        List<Box> boxes = LitematicaBridge.currentSelection();
        if (boxes.isEmpty()) return new Selection(boxes, Text.translatable(Msg.NO_SELECTION));
        if (boxes.size() > ZonePackets.MAX_BOXES) return new Selection(boxes, Text.translatable(Msg.TOO_MANY_BOXES));
        return new Selection(boxes, Text.translatable(Msg.SELECTION, boxes.size(), chunkCount(boxes)));
    }

    boolean usable() {
        return !boxes.isEmpty() && boxes.size() <= ZonePackets.MAX_BOXES;
    }

    private static long chunkCount(List<Box> boxes) {
        long sum = 0;
        for (Box b : boxes) {
            sum += ((b.maxX() >> 4) - (b.minX() >> 4) + 1L) * ((b.maxZ() >> 4) - (b.minZ() >> 4) + 1L);
        }
        // shortcut: a huge selection is not walked, so overlaps count twice; the server rejects it anyway
        if (sum > 100_000) return sum;
        return new ZoneSet(List.of(new Zone("", ZoneType.HALL, "", boxes))).chunks().size();
    }
}
