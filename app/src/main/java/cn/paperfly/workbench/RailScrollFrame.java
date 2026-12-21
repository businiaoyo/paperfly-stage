package cn.paperfly.workbench;

import java.util.function.Consumer;

/** Coalesces absolute side-rail positions, never the input used to recognize a gesture. */
final class RailScrollFrame {
    interface Commit { void apply(float offset); }

    private final Consumer<Runnable> post, remove;
    private final Commit commit;
    private Runnable pending;
    private float offset;

    RailScrollFrame(Consumer<Runnable> post, Consumer<Runnable> remove, Commit commit) {
        this.post = post;
        this.remove = remove;
        this.commit = commit;
    }

    void move(float next) {
        offset = next;
        if (pending != null) return;
        // The frame clock may already have dequeued a callback when we cancel it.
        pending = new Runnable() {
            @Override public void run() {
                if (pending != this) return;
                pending = null;
                commit.apply(offset);
            }
        };
        post.accept(pending);
    }

    boolean flush() {
        if (pending == null) return false;
        cancel();
        commit.apply(offset);
        return true;
    }

    /** A layout already in progress can use the latest position instead of committing twice. */
    float takeOr(float current) {
        if (pending == null) return current;
        cancel();
        return offset;
    }

    void cancel() {
        if (pending == null) return;
        remove.accept(pending);
        pending = null;
    }
}
