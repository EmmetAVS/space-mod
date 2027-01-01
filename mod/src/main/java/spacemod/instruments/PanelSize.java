package spacemod.instruments;

/** How large the in-flight panels are (UI-06 R8). */
public enum PanelSize {
    COMPACT, MINIMISED, FULL;

    public PanelSize next() {
        return values()[(ordinal() + 1) % values().length];
    }
}
