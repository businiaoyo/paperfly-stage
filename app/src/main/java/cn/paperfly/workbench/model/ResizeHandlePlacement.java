package cn.paperfly.workbench.model;

/** Placement of the Stage primary window's bottom corner resize handle(s). */
public enum ResizeHandlePlacement {
    LEFT("左侧"),
    RIGHT("右侧"),
    BOTH("双侧"),
    OFF("关闭");

    public static final ResizeHandlePlacement DEFAULT = LEFT;

    public final String label;

    ResizeHandlePlacement(String label) {
        this.label = label;
    }

    public boolean showsLeft() {
        return this == LEFT || this == BOTH;
    }

    public boolean showsRight() {
        return this == RIGHT || this == BOTH;
    }

    public boolean enabled() {
        return this != OFF;
    }
}
