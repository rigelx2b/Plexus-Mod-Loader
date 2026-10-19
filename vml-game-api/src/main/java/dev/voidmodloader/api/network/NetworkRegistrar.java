package dev.voidmodloader.api.network;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Declares a mod's network channels. A channel ID is {@code <mod id>:<path>} and carries one payload
 * type in both directions.
 *
 * <p><b>When:</b> inside common entrypoints, so both sides know the channel. Payloads on channels the
 * receiver does not know are dropped by the game, like any unknown custom payload.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface NetworkRegistrar {

    /**
     * Declares a channel.
     *
     * @throws IllegalArgumentException for an invalid or already used path ({@code VML-NETWORK-001})
     * @throws IllegalStateException after registration closed ({@code VML-NETWORK-002})
     */
    <T> PayloadChannel<T> channel(String path, PayloadCodec<T> codec);
}
