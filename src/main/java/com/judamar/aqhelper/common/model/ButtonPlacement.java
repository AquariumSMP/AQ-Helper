package com.judamar.aqhelper.common.model;

import java.util.List;

/** Where the extra button goes on Litematica's material list. */
public final class ButtonPlacement {
    private ButtonPlacement() {}

    public record Span(int x, int width) {}

    public record Spot(int x, int y, int height, boolean shortLabel) {}

    /**
     * bottomRow is the row at height - 22, empty on wide screens; menu is the button at height - 36.
     * The list above them ends at height - 36.
     */
    public static Spot place(int screenWidth, int screenHeight, int fullWidth, int shortWidth, List<Span> bottomRow,
            Span menu) {
        // an empty row counts as the left margin
        int end = bottomRow.stream().mapToInt(s -> s.x() + s.width()).max().orElse(10);
        if (end + fullWidth + 4 <= menu.x()) return new Spot(end + 2, screenHeight - 22, 20, false);
        // the strip under the menu button
        int right = screenWidth - 10;
        boolean shortLabel = right - fullWidth < end + 2;
        int x = Math.max(right - (shortLabel ? shortWidth : fullWidth), end + 2);
        return new Spot(x, screenHeight - 15, 14, shortLabel);
    }
}
