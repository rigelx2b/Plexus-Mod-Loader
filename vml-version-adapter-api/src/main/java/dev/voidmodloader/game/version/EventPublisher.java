package dev.voidmodloader.game.version;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.function.Consumer;

/** Lets version adapter hooks fire events to mod listeners. Implemented by the VML runtime. */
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
