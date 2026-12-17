package org.opentripplanner.raptor.api.request;

import org.opentripplanner.raptor.api.model.DominanceFunction;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * Calculates an extra, accumulated criterion (c2) that is compared in the pareto set alongside
 * arrival-time, number-of-transfers and c1 (generalized-cost).
 * <p>
 * The value is updated each time a passenger alights from a trip, so it can depend on both the
 * board and the alight stop. A path survives the search if it is better in at least one of the
 * criteria; the {@link #dominanceFunction()} decides what "better" means for c2.
 * <p>
 * This can not be combined with transit-group-priority, which uses the same c2 slot.
 */
public interface RaptorC2Calculator {
  /**
   * Return the new c2 value after riding {@code trip} from the stop at {@code boardStopPos} in
   * the trip pattern to the stop with index {@code alightStopIndex}.
   *
   * @param c2 the c2 value before boarding.
   */
  int alightC2(int c2, RaptorTripSchedule trip, int boardStopPos, int alightStopIndex);

  /**
   * The dominance function used for c2. It is run in the innermost loop of Raptor, so keep it
   * simple and side-effect free.
   */
  DominanceFunction dominanceFunction();
}
