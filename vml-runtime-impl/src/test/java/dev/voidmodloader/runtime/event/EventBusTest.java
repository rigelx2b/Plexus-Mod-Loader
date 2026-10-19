package dev.voidmodloader.runtime.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.voidmodloader.api.event.EventKey;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventBusTest {

    interface Ping {
        void ping(String message);
    }

    private static final EventKey<Ping> PING = EventKey.of("test:ping", Ping.class);

    @Test
    void listenersRunInRegistrationOrder() {
        EventBus bus = new EventBus();
        List<String> calls = new ArrayList<>();
        bus.registryFor("first").register(PING, message -> calls.add("first:" + message));
        bus.registryFor("second").register(PING, message -> calls.add("second:" + message));

        bus.publish(PING, listener -> listener.ping("hi"));

        assertEquals(List.of("first:hi", "second:hi"), calls);
    }

    @Test
    void aThrowingListenerIsDisabledWithoutAffectingOthers() {
        EventBus bus = new EventBus();
        List<String> calls = new ArrayList<>();
        bus.registryFor("broken").register(PING, message -> {
            throw new IllegalStateException("boom");
        });
        bus.registryFor("healthy").register(PING, calls::add);

        bus.publish(PING, listener -> listener.ping("one"));
        bus.publish(PING, listener -> listener.ping("two"));

        assertEquals(List.of("one", "two"), calls);
        assertEquals(1, bus.enabledListenerCount(PING));
    }

    @Test
    void reportsWhetherAnEventHasListeners() {
        EventBus bus = new EventBus();
        assertFalse(bus.hasListeners(PING));

        bus.registryFor("mod").register(PING, message -> {});

        assertTrue(bus.hasListeners(PING));
    }

    @Test
    void rejectsListenersOfTheWrongType() {
        EventBus bus = new EventBus();
        @SuppressWarnings({"unchecked", "rawtypes"})
        EventKey<Object> raw = (EventKey) PING;

        assertThrows(
                IllegalArgumentException.class, () -> bus.registryFor("mod").register(raw, new Object()));
    }
}
