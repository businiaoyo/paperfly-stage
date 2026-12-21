package cn.paperfly.workbench;

/** Side-rail motion in scene pixels. Only offset participates in layout; shift is visual only. */
final class RailScrollMotion {
    private static final double FRICTION = 5, SPRING = 30; // per second
    private float offset, max, density, shift, lastDy;
    private boolean caught, dragged, running;
    private long releaseNanos;
    private double start, velocity, flightSeconds, landing, pull, kick;

    float offset() { return offset; }
    float shift() { return shift; }
    boolean running() { return running; }
    boolean browsing() { return caught || dragged; }

    void begin(float current, float maximum, float scale) {
        caught = running;
        running = dragged = false;
        offset = current;
        max = maximum;
        density = scale;
        lastDy = 0;
        if (!caught) shift = 0;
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
        if ((pull == 0 && kick == 0) || t >= .32) cancel();
        else shift = (float) ((pull * (1 + SPRING * t) + kick * t) * Math.exp(-SPRING * t));
    }

    void cancel() {
        running = dragged = caught = false;
        shift = 0;
    }
}
