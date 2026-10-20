package dev.polyloader.api.network;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/**
 * Reads payload values written by {@link PayloadWriter}. Reading past the end throws
 * {@link IllegalStateException}, which drops the payload ({@code POLY-NETWORK-004}).
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface PayloadReader {

    /** Reads a {@code boolean}. */
    boolean readBoolean();

    /** Reads an {@code int}. */
    int readInt();

    /** Reads a {@code long}. */
    long readLong();

    /** Reads a {@code double}. */
    double readDouble();

    /** Reads a string. */
    String readString();

    /** Reads a byte array. */
    byte[] readBytes();

    /** Bytes not read yet. */
    int remaining();
}
