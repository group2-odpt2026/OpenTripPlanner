package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop;

import javax.annotation.Nullable;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.request.RaptorC2Calculator;
import org.opentripplanner.raptor.api.view.PatternRideView;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * This class is responsible for creating StopArrivals which support accumulated criteria ONE and TWO.
 */
public class StopArrivalFactoryC2<T extends RaptorTripSchedule> implements McStopArrivalFactory<T> {

  @Nullable
  private final RaptorC2Calculator c2Calculator;

  public StopArrivalFactoryC2() {
    this(null);
  }

  /**
   * @param c2Calculator if set, c2 is updated when alighting, see {@link RaptorC2Calculator}.
   */
  public StopArrivalFactoryC2(@Nullable RaptorC2Calculator c2Calculator) {
    this.c2Calculator = c2Calculator;
  }

  @Override
  public McStopArrival<T> createAccessStopArrival(
    int departureTime,
    RaptorAccessEgress accessPath
  ) {
    return new AccessStopArrivalC2<>(departureTime, accessPath);
  }

  @Override
  public McStopArrival<T> createTransitStopArrival(
    PatternRideView<T, McStopArrival<T>> ride,
    int alightStop,
    int stopArrivalTime,
    int c1
  ) {
    return new TransitStopArrivalC2<>(
      ride.prevArrival(),
      alightStop,
      stopArrivalTime,
      c1,
      c2Calculator == null
        ? ride.c2()
        : c2Calculator.alightC2(ride.c2(), ride.trip(), ride.boardStopPosition(), alightStop),
      ride.boardStopPosition(),
      ride.trip()
    );
  }

  @Override
  public McStopArrival<T> createTransferStopArrival(
    McStopArrival<T> previous,
    RaptorTransfer transfer,
    int arrivalTime
  ) {
    return new TransferStopArrivalC2<>(previous, transfer, arrivalTime);
  }
}
