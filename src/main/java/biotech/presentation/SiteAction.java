package biotech.presentation;

/** Operations requested by a player. Only the server can authorize and apply one to a construction plan. */
public enum SiteAction {

    BLUEPRINT,
    ROTATE,
    FLOOR,
    POWER,
    AUTO,
    CONFIRM,
    PAUSE,
    RETURN,
    CANCEL,
    INSPECT,
    REPLAY,
    RESET
}
