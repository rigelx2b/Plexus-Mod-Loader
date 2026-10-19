package dev.voidmodloader.api.content.block.entity;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.Optional;

/**
 * Gives a mod block per-position state that is saved with the world: a {@link
 * dev.voidmodloader.api.data.DataTree}, an optional inventory, and an optional server tick.
 *
 * @param inventoryRows rows of 9 slots (1–6), or 0 for no inventory. Blocks with an inventory open
 *     the game's chest-style menu when used (unless the block behaviour returns something other
 *     than {@code PASS}), drop their contents when broken, and work with hoppers.
 * @param menuTitle translation key or plain text shown above the menu
 * @param ticker server-side code run every tick, or empty
 * @param syncToClients whether data changes reach clients (for rendering or client logic); the
 *     inventory is synchronised through the menu either way
 */
@ApiStability(StabilityLevel.PREVIEW)
public record BlockEntityDefinition(
        int inventoryRows, String menuTitle, Optional<BlockEntityTicker> ticker, boolean syncToClients) {

    public BlockEntityDefinition {
        if (inventoryRows < 0 || inventoryRows > 6) {
            throw new IllegalArgumentException("inventoryRows must be 0-6: " + inventoryRows);
        }
        Objects.requireNonNull(menuTitle, "menuTitle");
        Objects.requireNonNull(ticker, "ticker");
    }

    /** A builder for a block entity with data only. */
    public static Builder builder() {
        return new Builder();
    }

    /** Builds a {@link BlockEntityDefinition}. */
    public static final class Builder {

        private int inventoryRows;
        private String menuTitle = "container.chest";
        private Optional<BlockEntityTicker> ticker = Optional.empty();
        private boolean syncToClients;

        private Builder() {}

        /** Adds an inventory of {@code rows} × 9 slots with a menu titled {@code title}. */
        public Builder inventory(int rows, String title) {
            this.inventoryRows = rows;
            this.menuTitle = title;
            return this;
        }

        /** Runs {@code ticker} on the server every tick. */
        public Builder ticker(BlockEntityTicker ticker) {
            this.ticker = Optional.of(ticker);
            return this;
        }

        /** Sends data changes to clients when {@link BlockEntityView#markChanged()} is called. */
        public Builder syncToClients() {
            this.syncToClients = true;
            return this;
        }

        /** Creates the definition. */
        public BlockEntityDefinition build() {
            return new BlockEntityDefinition(inventoryRows, menuTitle, ticker, syncToClients);
        }
    }
}
