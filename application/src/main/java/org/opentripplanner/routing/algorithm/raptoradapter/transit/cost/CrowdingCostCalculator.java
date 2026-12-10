package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorTransferConstraint;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;

public class CrowdingCostCalculator<T extends DefaultTripSchedule> implements
  RaptorCostCalculator<T> {

  private final RaptorCostCalculator<T> delegate;

  @Nullable
  private final double[] crowdingByPatternAndHour;

  private final double crowdingWeight;

  public CrowdingCostCalculator(
    RaptorCostCalculator<T> delegate,
    @Nullable double[] crowdingByPatternAndHour,
    double crowdingWeight
  ) {
    this.delegate = delegate;
    this.crowdingByPatternAndHour = crowdingByPatternAndHour;
    this.crowdingWeight = crowdingWeight;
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
    int baseCost = delegate.transitCost(transitDuration, tripScheduledBoarded);
    if (crowdingByPatternAndHour == null || crowdingWeight <= 0.0) {
      return baseCost;
    }
    double crowding = resolveCrowding(tripScheduledBoarded);
    int penalty = (int) Math.round(transitDuration * crowding * crowdingWeight * 100.0);
    return baseCost + penalty;
  }

  @Override
  public int transitArrivalCost(
    int boardCost,
    int alightSlack,
    int transitDuration,
    T trip,
    int toStopIndex
  ) {
    return delegate.transitArrivalCost(boardCost, alightSlack, transitDuration, trip, toStopIndex);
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

  private double resolveCrowding(T trip) {
    if (crowdingByPatternAndHour == null) {
      return 0.0;
    }
    int patternIdx = trip.pattern().patternIndex();
    int hour = 0;
    if (trip instanceof TripSchedule ts) {
      int depSec = ts.getOriginalTripTimes().getDepartureTime(0);
      if (depSec >= 0) {
        hour = Math.floorMod(depSec / 3600, 24);
      }
    }
    int idx = patternIdx * 24 + hour;
    if (idx < 0 || idx >= crowdingByPatternAndHour.length) {
      return 0.0;
    }
    return crowdingByPatternAndHour[idx];
  }
}
