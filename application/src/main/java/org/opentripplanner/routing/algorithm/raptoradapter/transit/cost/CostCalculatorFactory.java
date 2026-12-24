package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import java.time.LocalDate;
import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;

public class CostCalculatorFactory {

  public static <T extends DefaultTripSchedule> RaptorCostCalculator<T> createCostCalculator(
    GeneralizedCostParameters generalizedCostParameters,
    @Nullable int[] stopBoardAlightTransferCosts
  ) {
    return createCostCalculator(generalizedCostParameters, stopBoardAlightTransferCosts, null);
  }

  /**
   * @param searchDate 検索の基準日。混雑の「平日か土日祝か」の判定に使う（null なら平日）
   */
  public static <T extends DefaultTripSchedule> RaptorCostCalculator<T> createCostCalculator(
    GeneralizedCostParameters generalizedCostParameters,
    @Nullable int[] stopBoardAlightTransferCosts,
    @Nullable LocalDate searchDate
  ) {
    RaptorCostCalculator<T> calculator = new DefaultCostCalculator<>(
      generalizedCostParameters,
      stopBoardAlightTransferCosts
    );

    if (generalizedCostParameters.wheelchairEnabled()) {
      calculator = new WheelchairCostCalculator<>(
        calculator,
        generalizedCostParameters.wheelchairAccessibility()
      );
    }

    // append RouteCostCalculator to calculator stack if (un)preferred routes exist
    if (!generalizedCostParameters.unpreferredPatterns().isEmpty()) {
      calculator = new PatternCostCalculator<>(
        calculator,
        generalizedCostParameters.unpreferredPatterns(),
        generalizedCostParameters.unnpreferredCost()
      );
    }

    // 酔いの表が読み込めていれば、酔いのコストを重ねる（-Dsickness.dir=... で指定）
    SicknessData sicknessData = SicknessData.instance();
    if (sicknessData != null) {
      calculator = new SicknessCostCalculator<>(calculator, sicknessData);
    }

    // 混雑（-Dburden.crowding=on のときだけ）。c1 に足す
    var burden = BurdenConfig.get();
    CrowdingSource crowding = burden.crowdingSource();
    if (crowding != null) {
      calculator = new BurdenCrowdingCostCalculator<>(
        calculator,
        crowding,
        burden.crowdingSeconds(),
        searchDate
      );
    }

    return calculator;
  }
}
