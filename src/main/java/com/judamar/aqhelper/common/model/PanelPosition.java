package com.judamar.aqhelper.common.model;

/** Where the list panel sits on the screen. The names are saved in the options file. */
public enum PanelPosition {
    TOP_LEFT(Msg.POSITION_TOP_LEFT, 0, 0),
    LEFT(Msg.POSITION_LEFT, 0, 1),
    BOTTOM_LEFT(Msg.POSITION_BOTTOM_LEFT, 0, 2),
    TOP_RIGHT(Msg.POSITION_TOP_RIGHT, 2, 0),
    RIGHT(Msg.POSITION_RIGHT, 2, 1),
    BOTTOM_RIGHT(Msg.POSITION_BOTTOM_RIGHT, 2, 2);

    private final String key;
    /** In halves of the free space. */
    private final int column;
    private final int row;

    PanelPosition(String key, int column, int row) {
        this.key = key;
        this.column = column;
        this.row = row;
    }

    public String key() {
        return key;
    }

    public int x(int window, int panel) {
        return Math.max(0, window - panel) * column / 2;
    }

    public int y(int window, int panel) {
        return Math.max(0, window - panel) * row / 2;
    }
}
