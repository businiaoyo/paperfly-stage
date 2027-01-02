package cn.paperfly.workbench;

/** Side-rail motion in scene pixels. Only offset participates in layout; shift is visual only. */
final class RailScrollMotion {
    private static final double FRICTION = 5, SPRING = 30; // per second
    private static final float CATCH_SPEED = 260; // dp/s
    private float offset, max, density, shift, lastDy;
    private boolean caught, dragged, running;
    private long releaseNanos;
    private double start, velocity, flightSeconds, landing, pull, kick;

    float offset() { return offset; }
    float shift() { return shift; }
    boolean running() { return running; }
    boolean browsing() { return caught || dragged; }

    void begin(float current, float maximum, float scale, long nowNanos) {
        // Test speed at DOWN, but freeze the last presented pose for hit testing and re-grabs.
        double seconds = nowNanos <= releaseNanos ? 0 : (nowNanos - releaseNanos) / 1e9;
        caught = running && seconds < flightSeconds
                && Math.abs(velocity) * Math.exp(-FRICTION * seconds) >= CATCH_SPEED * scale;
        running = dragged = false;
        max = Math.max(0f, maximum);
        offset = Math.max(0f, Math.min(max, current));
        density = scale;
        lastDy = 0;
        if (max <= .5f) shift = 0;
        else if ((shift > 0f && offset > 0f) || (shift < 0f && offset < max)) shift = 0;
    }

    /** Keep range, position and rebound consistent when card count or layout bounds change. */
    void syncBounds(float maximum) {
        max = Math.max(0f, maximum);
        if (max <= .5f) {
            offset = 0f;
            shift = 0f;
            running = false;
            return;
        }
        float clamped = Math.max(0f, Math.min(max, offset));
        if (clamped != offset) {
            offset = clamped;
            shift = 0f;
        } else if ((shift > 0f && offset > 0f) || (shift < 0f && offset < max)) {
            shift = 0f;
        }
        if (running) {
            running = false;
            shift = 0f;
        }
    }

    /** Absolute drag after axis lock. Reversing spends only the visible pull, not hidden travel. */
    void drag(float dy) {
        if (max <= .5f || dy == lastDy) return;
        dragged = true;
        float next = offset - shift - (dy - lastDy);
        lastDy = dy;
        offset = Math.max(0, Math.min(max, next));
        float excess = offset - next;
        float held = shift * excess > 0 ? Math.abs(shift) : 0;
        float extra = Math.abs(excess) - held;
        float limit = 32 * density;
        shift = extra <= 0 ? excess : Math.copySign(
                limit - (limit - held) * (float) Math.exp(-extra / (2 * limit)), excess);
    }

    /** Solve the first edge crossing once so a long frame cannot skip or prolong the rebound. */
    boolean release(float fingerVelocity, long nowNanos) {
        float speed = dragged ? Math.min(Math.abs(fingerVelocity), 4500 * density) : 0;
        caught = dragged = false;
        if (max <= .5f) {
            offset = 0f;
            shift = 0f;
            running = false;
            return false;
        }
        releaseNanos = nowNanos;
        start = landing = offset;
        pull = shift;
        flightSeconds = kick = 0;
        if (shift == 0 && speed >= 120 * density) {
            velocity = Math.copySign(speed, -fingerVelocity);
            double edge = velocity > 0 ? max : 0;
            double impact = speed - FRICTION * Math.abs(edge - start);
            double stop = 18 * density;
            flightSeconds = Math.log(speed / Math.max(stop, impact)) / FRICTION;
            if (impact > stop) {
                landing = edge;
                // Peak of t * exp(-spring * t) is 1 / (spring * e).
                kick = Math.copySign(Math.min(impact, 32 * density * SPRING * Math.E), -velocity);
            } else {
                landing += Math.copySign((speed - stop) / FRICTION, velocity);
            }
        }
        running = flightSeconds > 0 || pull != 0 || kick != 0;
        return running;
    }

    void step(long frameNanos) {
        if (!running || frameNanos <= releaseNanos) return;
        double seconds = (frameNanos - releaseNanos) / 1e9;
        if (seconds < flightSeconds) {
            offset = (float) (start + velocity * (1 - Math.exp(-FRICTION * seconds)) / FRICTION);
            return;
        }
        offset = (float) landing;
        double t = seconds - flightSeconds;
        if ((pull == 0 && kick == 0) || t >= .32) {
            cancel();
            return;
        }
        shift = (float) ((pull * (1 + SPRING * t) + kick * t) * Math.exp(-SPRING * t));
        // An impact starts at zero too. Wait until its peak before testing for rest.
        if ((kick == 0 || t > 1.0 / SPRING) && Math.abs(shift) < .5f) cancel();
    }

    void cancel() {
        running = dragged = caught = false;
        shift = 0;
    }

    /** Vertical hit test synced with visual rebound shift. */
    static boolean hitsVerticalBounds(StageLayout.Bounds bounds, float shift, float localY, float pad) {
        float top = bounds.top + shift;
        float bottom = bounds.bottom + shift;
        return localY >= top - pad && localY <= bottom + pad;
    }
}
