package org.opentripplanner.raptor.rangeraptor.multicriteria.ride;

import org.opentripplanner.raptor.api.request.RaptorC2Calculator;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.spi.RaptorTripPattern;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * Creates {@link PatternRideC2}s for a search using a {@link RaptorC2Calculator}. The c2 value
 * is carried over unchanged when boarding; it is updated when alighting, because the
 * calculator needs both the board and the alight stop.
 */
public class C2CalculatorRideFactory<T extends RaptorTripSchedule> implements
  PatternRideFactory<T, PatternRideC2<T>> {

  @Override
  public PatternRideC2<T> createPatternRide(
    McStopArrival<T> prevArrival,
    int boardStopPosition,
    int boardTime,
    int boardCost1,
    int relativeC1,
    T trip
  ) {
    return new PatternRideC2<>(
      prevArrival,
      boardStopPosition,
      boardTime,
      boardCost1,
      relativeC1,
      prevArrival.c2(),
      trip.tripSortIndex(),
      trip
    );
  }

  @Override
  public void prepareForTransitWith(RaptorTripPattern pattern) {
    // Nothing to do, c2 is calculated when alighting
  }
}
