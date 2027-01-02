package cn.paperfly.workbench.data;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public class MouseRoutePreferencesTest {
    private final AtomicReference<String> data = new AtomicReference<>();

    private MouseRoutePreferences open() {
        return new MouseRoutePreferences(data::get, data::set);
    }

    @Test public void legacyUsesConnectedOutputAndNeverPersistsItsId() {
        MouseRoutePreferences route = open();
        assertTrue(route.direct());
        assertEquals(99, route.target(99));
        assertEquals(0, route.target(0));
        assertEquals(0, route.target(-1));
        assertNull(data.get());
    }

    @Test public void forwardingReleasesAndStaysReleasedAcrossReconnectAndRestart() {
        MouseRoutePreferences route = open();
        assertTrue(route.select(false));
        assertEquals(0, route.target(99));
        assertEquals("1:forward", data.get());
        route = open();
        assertFalse(route.direct());
        assertEquals(0, route.target(101));
        assertTrue(route.select(true));
        assertEquals("1:direct", data.get());
        assertEquals(101, route.target(101));
        assertEquals(102, open().target(102));
    }

    @Test public void unknownOrUnreadableDataOnlyChangesTheCurrentSession() {
        for (String raw : new String[]{"", "1:unknown", "2:forward"}) {
            data.set(raw);
            MouseRoutePreferences route = open();
            assertTrue(route.direct());
            assertFalse(route.select(false));
            assertEquals(0, route.target(99));
            assertEquals(raw, data.get());
        }
        MouseRoutePreferences wrongType = new MouseRoutePreferences(
                () -> { throw new ClassCastException(); }, ignored -> fail());
        assertFalse(wrongType.select(false));
        assertFalse(wrongType.direct());
    }

    @Test public void failedWriteAllowsRetryWithoutRevertingLiveRoute() {
        MouseRoutePreferences route = new MouseRoutePreferences(data::get, value -> {
            if (data.get() == null) throw new IllegalStateException();
            data.set(value);
        });
        assertFalse(route.select(false));
        assertEquals(0, route.target(99));
        data.set("1:direct");
        assertTrue(route.select(false));
        assertEquals(0, open().target(99));
    }
}
