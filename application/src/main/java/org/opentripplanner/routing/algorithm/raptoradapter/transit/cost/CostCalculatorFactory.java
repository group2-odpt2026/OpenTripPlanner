package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;

public class CostCalculatorFactory {

  public static <T extends DefaultTripSchedule> RaptorCostCalculator<T> createCostCalculator(
    GeneralizedCostParameters generalizedCostParameters,
    @Nullable int[] stopBoardAlightTransferCosts
  ) {
    return createCostCalculator(generalizedCostParameters, stopBoardAlightTransferCosts, null, 0.0);
  }

  // ★ ここに追加：混雑度配列と重みを受け取れるオーバーロード
  public static <T extends DefaultTripSchedule> RaptorCostCalculator<T> createCostCalculator(
    GeneralizedCostParameters generalizedCostParameters,
    @Nullable int[] stopBoardAlightTransferCosts,
    @Nullable double[] crowdingByPatternAndHour,
    double crowdingWeight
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

    // ★ ここに追加：return calculator; の直前でラップする
    if (crowdingByPatternAndHour != null && crowdingWeight > 0.0) {
      calculator = new CrowdingCostCalculator<>(
        calculator,
        crowdingByPatternAndHour,
        crowdingWeight
      );
    }

    return calculator;
  }
}

/*package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;

public class CostCalculatorFactory {

  public static <T extends DefaultTripSchedule> RaptorCostCalculator<T> createCostCalculator(
    GeneralizedCostParameters generalizedCostParameters,
    @Nullable int[] stopBoardAlightTransferCosts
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

    return calculator;
  }
}
*/
