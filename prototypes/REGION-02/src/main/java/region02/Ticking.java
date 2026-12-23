package region02;

/** Whether a craft's own tick has run since the manager last looked, which decides what a log row measures. */
final class Ticking {
    /**
     * @param before the craft's tick count when last looked at, or null the first time
     * @param tickCount its tick count now
     * @return true if the craft's own tick placed it this tick. A craft seen for the first time with no
     *     tick behind it was added after the level's entities ticked, so nothing has placed it yet; its
     *     placing is then the manager's, and it is the placed position that the log must record
     *     (a row logged before that showed one tick of the craft's drift as an error of 5.7 mm in the
     *     session of 22 December)
     */
    static boolean ticked(Integer before, int tickCount) {
        return before == null ? tickCount > 0 : before != tickCount;
    }

    private Ticking() {}
}
