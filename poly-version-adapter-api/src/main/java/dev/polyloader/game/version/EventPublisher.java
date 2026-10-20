package dev.polyloader.game.version;

import dev.polyloader.api.event.EventKey;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import java.util.function.Consumer;

/** Lets version adapter hooks fire events to mod listeners. Implemented by the PolyLoader runtime. */
@ApiStability(StabilityLevel.INTERNAL)
public interface EventPublisher {

    /**
     * Calls {@code invocation} for every enabled listener of {@code event}, in registration order.
     * Listener failures are isolated and reported; this method does not throw them.
     */
    <L> void publish(EventKey<L> event, Consumer<L> invocation);

    /** Whether anyone listens to {@code event}; lets hot hooks skip building event data. */
    boolean hasListeners(EventKey<?> event);
}
