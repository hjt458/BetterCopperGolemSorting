package dev.bettercoppergolemsorting.courage;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.jetbrains.annotations.Nullable;

/** The only public entry point for reading or changing a copper golem's courage. */
public final class CourageService {
    private static final CourageCalculator CALCULATOR = new DefaultCourageCalculator();
    private static final Map<UUID, CourageModel> MODELS = new ConcurrentHashMap<>();

    private CourageService() {}

    public static CourageData get(CopperGolem golem) {
        return golem.getData(CourageAttachment.COURAGE.get());
    }

    public static boolean hasStoredData(CopperGolem golem) {
        return golem.getExistingDataOrNull(CourageAttachment.COURAGE.get()) != null;
    }

    public static void set(CopperGolem golem, CourageData data) {
        golem.setData(CourageAttachment.COURAGE.get(), data);
        MODELS.remove(golem.getUUID());
    }

    public static void update(CopperGolem golem, UnaryOperator<CourageData> updater) {
        set(golem, updater.apply(get(golem)));
    }

    public static void addBaseCourage(CopperGolem golem, float delta) {
        update(golem, data -> data.addBaseCourage(delta));
    }

    /** Non-linear kill growth; weight is 1.0 for a normal monster, 2.0 for a large one. */
    public static void addKillGrowth(CopperGolem golem, float weight, float perKill) {
        update(golem, data -> {
            float delta = perKill * data.killGrowth() * weight * (1.0F - data.baseCourage()) / 2.0F;
            return data.addBaseCourage(delta);
        });
    }

    public static void initializeIfMissing(CopperGolem golem, RandomSource random) {
        if (!hasStoredData(golem)) {
            set(golem, CourageData.initial(random));
        }
    }

    public static void clear(CopperGolem golem) {
        MODELS.remove(golem.getUUID());
        CourageScheduler.clear(golem);
    }

    /** Collects new inputs; only ALERT/FLEE/threshold/debug entry points should call this. */
    public static void refresh(
            CopperGolem golem, CourageRefreshReason reason, @Nullable LivingEntity alertCandidate) {
        if (!(golem.level() instanceof ServerLevel level)) {
            return;
        }
        long gameTime = level.getGameTime();
        CourageInputs inputs = CourageCollector.collect(level, golem, alertCandidate);
        MODELS.compute(
                golem.getUUID(),
                (id, existing) -> {
                    if (existing == null) {
                        return new CourageModel(inputs, alertCandidate, gameTime);
                    }
                    existing.update(inputs, alertCandidate, gameTime);
                    return existing;
                });
    }

    /** Debug read: always fresh. Gameplay code should use {@link #result(CopperGolem, LivingEntity)}. */
    public static CourageResult result(CopperGolem golem) {
        if (!(golem.level() instanceof ServerLevel level)) {
            return empty(null);
        }
        refresh(golem, CourageRefreshReason.DEBUG, null);
        CourageModel model = MODELS.get(golem.getUUID());
        return model == null ? empty(level) : model.result(CALCULATOR, level.getGameTime());
    }

    /** Lazy gameplay read: collects only when a model is missing or its alert candidate changed. */
    public static CourageResult result(CopperGolem golem, @Nullable LivingEntity alertCandidate) {
        if (!(golem.level() instanceof ServerLevel level)) {
            return empty(null);
        }
        CourageModel model = MODELS.get(golem.getUUID());
        boolean changed = model == null
                || (alertCandidate != null && model.candidate() != alertCandidate)
                || (alertCandidate == null && model.candidate() != null);
        if (changed) {
            refresh(
                    golem,
                    alertCandidate == null ? CourageRefreshReason.DEBUG : CourageRefreshReason.ALERT,
                    alertCandidate);
            model = MODELS.get(golem.getUUID());
        }
        return model == null ? empty(level) : model.result(CALCULATOR, level.getGameTime());
    }

    public static @Nullable CourageModel model(CopperGolem golem) {
        return MODELS.get(golem.getUUID());
    }

    private static CourageResult empty(@Nullable ServerLevel level) {
        long gameTime = level == null ? 0L : level.getGameTime();
        return new CourageResult(0.0F, 0.0F, 0.0F, 0.0F, CourageStage.STEADY, gameTime);
    }
}
