package biotech.presentation;

/** Fixed requests only. The server owns the player, item, settings and cost of each operation. */
public enum FlytrapAction {

    TOGGLE_PAUSE,
    CANCEL,
    TOGGLE_LEAVES,
    TOGGLE_SPARE,
    LEARN_GROWTH,
    LEARN_EFFICIENCY,
    SELECT_GROWTH,
    SELECT_EFFICIENCY,
    SELECT_NONE,
    INSTALL,
    REMOVE,
    TRANSFER
}
