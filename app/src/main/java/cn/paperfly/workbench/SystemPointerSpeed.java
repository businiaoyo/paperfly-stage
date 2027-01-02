package cn.paperfly.workbench;

import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/** One settings row. Only the latest queued adjustment may update the row. */
final class SystemPointerSpeed {
    static final int MIN = -7, MAX = 7, DEFAULT = 0;
    static final String KEY = "pointer_speed";

    interface Writer {
        boolean write(int value) throws Exception;
    }

    record State(Integer value, boolean editable, String error) {}

    private final Executor worker, ui;
    private final IntSupplier read;
    private final Writer writer;
    private volatile int generation;

    SystemPointerSpeed(Executor worker, Executor ui, IntSupplier read, Writer writer) {
        this.worker = worker;
        this.ui = ui;
        this.read = read;
        this.writer = writer;
    }

    static int clamp(int speed) {
        return Math.min(MAX, Math.max(MIN, speed));
    }

    void request(Integer requested, Consumer<State> render) {
        int ticket = ++generation;
        worker.execute(() -> {
            if (ticket != generation) return;
            State state = apply(requested);
            ui.execute(() -> {
                if (ticket == generation) render.accept(state);
            });
        });
    }

    private State apply(Integer requested) {
        boolean success = writer != null;
        if (requested != null && success) {
            try {
                success = writer.write(clamp(requested));
            } catch (Exception | LinkageError unsupported) {
                success = false;
            }
        }
        int actual;
        try {
            actual = clamp(read.getAsInt());
        } catch (RuntimeException denied) {
            return new State(null, false, "无法读取系统指针速度，请在系统设置中调节");
        }
        if (writer == null) return new State(actual, false, "服务未连接或版本过旧，请重新激活后再调节");
        if (!success || (requested != null && actual != clamp(requested))) {
            return new State(actual, true, "未能更改系统指针速度，请检查服务连接或在系统设置中调节");
        }
        return new State(actual, true, null);
    }
}
