package dev.voidmodloader.api.permission;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Decides permissions, for example from a permissions file or groups. Providers are asked in
 * registration order; the first answer other than {@link PermissionResult#UNDECIDED} counts. Called
 * on the server thread, often (command suggestions); keep it fast.
 */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface PermissionProvider {

    PermissionResult check(PlayerView player, PermissionNode node);
}
