package dev.voidmodloader.game.layer.v26_2.content;

import dev.voidmodloader.api.content.block.state.BlockProperty;
import dev.voidmodloader.api.content.block.state.BlockStateView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.game.layer.v26_2.Views;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/** Converts Native API block properties and values to the game's and back. */
public final class BlockStates {

    private BlockStates() {}

    /** A new game property for a mod block. */
    static Property<?> create(BlockProperty<?> property) {
        return switch (property) {
            case BlockProperty.BooleanProperty bool -> BooleanProperty.create(bool.name());
            case BlockProperty.IntegerProperty integer ->
                IntegerProperty.create(integer.name(), integer.min(), integer.max());
            case BlockProperty.DirectionProperty direction ->
                EnumProperty.create(
                        direction.name(),
                        Direction.class,
                        direction.values().stream().map(BlockStates::toGame).toList());
        };
    }

    /** The game property of {@code state} matching {@code property} by name and value type, or null. */
    static Property<?> gameProperty(BlockState state, BlockProperty<?> property) {
        Property<?> game = state.getBlock().getStateDefinition().getProperty(property.name());
        if (game == null) {
            return null;
        }
        Class<?> expected = switch (property) {
            case BlockProperty.BooleanProperty ignored -> Boolean.class;
            case BlockProperty.IntegerProperty ignored -> Integer.class;
            case BlockProperty.DirectionProperty ignored -> Direction.class;
        };
        return game.getValueClass() == expected ? game : null;
    }

    /** {@code state} with {@code property} set to {@code value}; validates both. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <T> BlockState with(BlockState state, BlockProperty<T> property, T value) {
        Property game = gameProperty(state, property);
        if (game == null) {
            throw new IllegalArgumentException(Views.blockId(state.getBlock()) + " has no property " + property.name());
        }
        Comparable gameValue = (Comparable) toGameValue(value);
        if (!game.getPossibleValues().contains(gameValue)) {
            throw new IllegalArgumentException(
                    value + " is not allowed for " + property.name() + "; allowed: " + game.getPossibleValues());
        }
        return state.setValue(game, gameValue);
    }

    /** A snapshot view of {@code state}. */
    public static BlockStateView view(BlockState state) {
        return new StateView(state);
    }

    static Direction toGame(dev.voidmodloader.api.world.Direction direction) {
        return Direction.valueOf(direction.name());
    }

    static dev.voidmodloader.api.world.Direction fromGame(Direction direction) {
        return dev.voidmodloader.api.world.Direction.valueOf(direction.name());
    }

    private static Object toGameValue(Object value) {
        return value instanceof dev.voidmodloader.api.world.Direction direction ? toGame(direction) : value;
    }

    private static Object fromGameValue(Object value) {
        return value instanceof Direction direction ? fromGame(direction) : value;
    }

    private record StateView(BlockState state) implements BlockStateView {

        @Override
        public ResourceId block() {
            return Views.blockId(state.getBlock());
        }

        @Override
        public boolean has(BlockProperty<?> property) {
            return gameProperty(state, property) != null;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(BlockProperty<T> property) {
            Property<?> game = gameProperty(state, property);
            if (game == null) {
                throw new IllegalArgumentException(block() + " has no property " + property.name());
            }
            return (T) fromGameValue(state.getValue(game));
        }

        @Override
        public String toString() {
            List<String> values = Arrays.stream(state.getProperties().toArray(Property<?>[]::new))
                    .map(property -> property.getName() + "=" + state.getValue(property))
                    .toList();
            return block().toString() + values;
        }
    }
}
