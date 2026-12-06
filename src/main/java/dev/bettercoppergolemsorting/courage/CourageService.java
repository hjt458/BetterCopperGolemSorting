package dev.bettercoppergolemsorting.courage;

import java.util.function.UnaryOperator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** The only public entry point for reading or changing a copper golem's courage. */
public final class CourageService {
    private static final CourageCalculator CALCULATOR = new DefaultCourageCalculator();

    private CourageService() {}

    public static CourageData get(CopperGolem golem) {
        return golem.getData(CourageAttachment.COURAGE.get());
    }

    public static boolean hasStoredData(CopperGolem golem) {
        return golem.getExistingDataOrNull(CourageAttachment.COURAGE.get()) != null;
    }

    public static void set(CopperGolem golem, CourageData data) {
        golem.setData(CourageAttachment.COURAGE.get(), data);
    }

    public static void update(CopperGolem golem, UnaryOperator<CourageData> updater) {
        set(golem, updater.apply(get(golem)));
    }

    public static void addBaseCourage(CopperGolem golem, float delta) {
        update(golem, data -> data.addBaseCourage(delta));
    }

    public static void initializeIfMissing(CopperGolem golem, RandomSource random) {
        if (!hasStoredData(golem)) {
            set(golem, CourageData.initial(random));
        }
    }

    public static CourageResult result(CopperGolem golem) {
        long gameTime = golem.level().getGameTime();
        return CALCULATOR.calculate(golem, get(golem), gameTime);
    }
}
