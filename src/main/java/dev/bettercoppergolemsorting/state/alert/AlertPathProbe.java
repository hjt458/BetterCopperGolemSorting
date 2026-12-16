package dev.bettercoppergolemsorting.state.alert;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * Side-effect-free reachability probe. It deliberately creates its own {@link PathFinder} instead
 * of calling {@code entity.getNavigation().createPath}, which would write the entity's target and
 * stuck timer.
 */
public final class AlertPathProbe {
    private static final int MAX_PATH_LENGTH = 32;
    private static final int MAX_VISITED_NODES = 256;

    private AlertPathProbe() {}

    public static boolean canReach(ServerLevel level, LivingEntity from, LivingEntity to) {
        if (from.level() != to.level()) {
            return false;
        }
        return canReach(level, from, to.blockPosition());
    }

    public static boolean canReach(ServerLevel level, LivingEntity from, BlockPos target) {
        if (!(from instanceof Mob mob)) {
            return false;
        }
        BlockPos start = from.blockPosition();
        PathNavigationRegion region = new PathNavigationRegion(
                level,
                start.offset(-MAX_PATH_LENGTH, -16, -MAX_PATH_LENGTH),
                start.offset(MAX_PATH_LENGTH, 16, MAX_PATH_LENGTH));
        PathFinder finder = new PathFinder(new WalkNodeEvaluator(), MAX_VISITED_NODES);
        Path path = finder.findPath(region, mob, Set.of(target), MAX_PATH_LENGTH, 0, 1.0F);
        return path != null && path.canReach();
    }
}
