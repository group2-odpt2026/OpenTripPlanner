package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import java.time.LocalDate;
import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorCostConverter;
import org.opentripplanner.raptor.spi.RaptorTransferConstraint;

/**
 * 混雑のコストを c1 に足す：混雑の量（S_crowd × √乗車分）× crowdingSeconds（秒）。
 * <p>
 * c1 方式でも pareto 方式でも同じように足すので、2つの方式の違いは「c2 で比べるかどうか」だけになる。
 */
class BurdenCrowdingCostCalculator<T extends DefaultTripSchedule> implements
  RaptorCostCalculator<T> {

  private final RaptorCostCalculator<T> delegate;
  private final CrowdingSource crowding;
  private final double secondsPerUnit;

  /** 検索の基準日（平日か土日祝かの判定に使う）。null なら平日 */
  @Nullable
  private final LocalDate searchDate;

  BurdenCrowdingCostCalculator(
    RaptorCostCalculator<T> delegate,
    CrowdingSource crowding,
    double secondsPerUnit,
    @Nullable LocalDate searchDate
  ) {
    this.delegate = delegate;
    this.crowding = crowding;
    this.secondsPerUnit = secondsPerUnit;
    this.searchDate = searchDate;
  }

  @Override
  public int boardingCost(
    boolean firstBoarding,
    int prevArrivalTime,
    int boardStopIndex,
    int boardTime,
    T trip,
    RaptorTransferConstraint transferConstraints
  ) {
    return delegate.boardingCost(
      firstBoarding,
      prevArrivalTime,
      boardStopIndex,
      boardTime,
      trip,
      transferConstraints
    );
  }

  @Override
  public int transitCost(int transitDuration, T tripScheduledBoarded) {
    return delegate.transitCost(transitDuration, tripScheduledBoarded);
  }

  @Override
  public int transitArrivalCost(
    int boardCost,
    int alightSlack,
    int transitDuration,
    T trip,
    int toStopIndex
  ) {
    int cost = delegate.transitArrivalCost(
      boardCost,
      alightSlack,
      transitDuration,
      trip,
      toStopIndex
    );
    // 降りたバス停と乗ったバス停の位置を探す（乗った時刻 = 降りた時刻 - 乗っていた時間）
    var pattern = trip.pattern();
    for (int alight = pattern.numberOfStopsInPattern() - 1; alight > 0; alight--) {
      if (pattern.stopIndex(alight) != toStopIndex) {
        continue;
      }
      int boardTime = trip.arrival(alight) - transitDuration;
      for (int board = alight - 1; board >= 0; board--) {
        if (trip.departure(board) == boardTime) {
          double units = crowding.units(trip, board, alight, searchDate);
          return units > 0 ? cost + RaptorCostConverter.toRaptorCost(units * secondsPerUnit) : cost;
        }
      }
    }
    return cost;
  }

  @Override
  public int waitCost(int waitTimeInSeconds) {
    return delegate.waitCost(waitTimeInSeconds);
  }

  @Override
  public int calculateRemainingMinCost(
    int minTravelDuration,
    int minNumTransfers,
    int fromStopIndex
  ) {
    return delegate.calculateRemainingMinCost(minTravelDuration, minNumTransfers, fromStopIndex);
  }

  @Override
  public int costEgress(int stopIndex, boolean egressHasRides) {
    return delegate.costEgress(stopIndex, egressHasRides);
  }
}
