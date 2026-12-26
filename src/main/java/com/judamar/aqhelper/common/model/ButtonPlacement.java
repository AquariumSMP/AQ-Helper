package com.judamar.aqhelper.common.model;

import java.util.Comparator;
import java.util.List;

/** Where an extra button fits in the bottom row of a screen. */
public final class ButtonPlacement {
    private ButtonPlacement() {}

    public record Span(int x, int width) {}

    public record Spot(int x, int y, int height) {}

    /** row is not empty; its rightmost button is the menu one, which keeps the right corner. */
    public static Spot place(int screenWidth, int screenHeight, int buttonWidth, List<Span> row) {
        Span menu = row.stream().max(Comparator.comparingInt(Span::x)).orElseThrow();
        int end = row.stream().filter(s -> s != menu).mapToInt(s -> s.x() + s.width()).max().orElse(0);
        if (end + buttonWidth + 4 <= menu.x()) return new Spot(end + 2, screenHeight - 22, 20);
        return new Spot(screenWidth - 10 - buttonWidth, screenHeight - 36, 14);
    }
}
