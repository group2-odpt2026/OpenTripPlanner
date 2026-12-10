package org.opentripplanner.routing.algorithm.raptoradapter.transit.request;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripPatternForDate;
import org.opentripplanner.transit.model.network.RoutingTripPattern;
import org.opentripplanner.transit.model.network.grouppriority.TransitGroupPriorityService;
import org.opentripplanner.utils.time.DurationUtils;
import org.opentripplanner.utils.time.ServiceDateUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class RaptorRoutingRequestTransitDataCreator {

  private static final Logger LOG = LoggerFactory.getLogger(
    RaptorRoutingRequestTransitDataCreator.class
  );

  private final RaptorTransitData raptorTransitData;
  private final ZonedDateTime transitSearchTimeZero;
  private final LocalDate departureDate;

  RaptorRoutingRequestTransitDataCreator(
    RaptorTransitData raptorTransitData,
    ZonedDateTime transitSearchTimeZero
  ) {
    this.raptorTransitData = raptorTransitData;
    this.transitSearchTimeZero = transitSearchTimeZero;
    this.departureDate = transitSearchTimeZero.toLocalDate();
  }

  List<TripPatternForDates> createTripPatterns(
    int additionalPastSearchDays,
    int additionalFutureSearchDays,
    TransitDataProviderFilter filter,
    TransitGroupPriorityService transitGroupPriorityService
  ) {
    List<TripPatternForDate> tripPatternForDates = getTripPatternsForDateRange(
      additionalPastSearchDays,
      additionalFutureSearchDays,
      filter
    );

    return merge(transitSearchTimeZero, tripPatternForDates, filter, transitGroupPriorityService);
  }

  List<TripPatternForDates> createPatternIndex(List<TripPatternForDates> tripPatterns) {
    return tripPatterns;
  }

  List<int[]> createTripPatternsPerStop(List<TripPatternForDates> tripPatterns) {
    int stopCount = raptorTransitData.getStopCount();
    List<List<Integer>> perStop = new ArrayList<>(stopCount);
    for (int i = 0; i < stopCount; i++) {
      perStop.add(new ArrayList<>());
    }
    for (int routeIndex = 0; routeIndex < tripPatterns.size(); routeIndex++) {
      var pattern = tripPatterns.get(routeIndex).getTripPattern().getPattern();
      for (int i = 0; i < pattern.numberOfStops(); i++) {
        int stopIndex = pattern.getStop(i).getIndex();
        if (stopIndex >= 0 && stopIndex < stopCount) {
          perStop.get(stopIndex).add(routeIndex);
        }
      }
    }
    List<int[]> result = new ArrayList<>(stopCount);
    for (List<Integer> list : perStop) {
      result.add(list.stream().mapToInt(Integer::intValue).toArray());
    }
    return result;
  }

  private static List<TripPatternForDate> filterActiveTripPatterns(
    RaptorTransitData raptorTransitData,
    LocalDate date,
    boolean firstDay,
    TransitDataProviderFilter filter
  ) {
    // On the first search day we want to add both TripPatternsForDate objects that start that day
    // and any previous day, while on subsequent search days we only want to add the
    // TripPatternForDate objects that start on that particular day. This is to prevent duplicates.
    // This was previously a stream, but was unrolled for improved performance.
    Collection<TripPatternForDate> tripPatternsForDate =
      raptorTransitData.getTripPatternsForRunningDate(date);

    List<TripPatternForDate> result = new ArrayList<>(tripPatternsForDate.size());
    for (TripPatternForDate p : tripPatternsForDate) {
      if (firstDay || p.getStartOfRunningPeriod().equals(date)) {
        var tripTimesFilter = filter.createTripFilter(p.getTripPattern().getPattern());
        if (tripTimesFilter == null) {
          continue;
        }
        TripPatternForDate tripPatternForDate = p.newWithFilteredTripTimes(tripTimesFilter);
        if (tripPatternForDate != null) {
          result.add(tripPatternForDate);
        }
      }
    }
    return result;
  }

  private List<TripPatternForDate> getTripPatternsForDateRange(
    int additionalPastSearchDays,
    int additionalFutureSearchDays,
    TransitDataProviderFilter filter
  ) {
    List<TripPatternForDate> tripPatternForDates = new ArrayList<>();
    long start = System.currentTimeMillis();

    // This filters trips by the search date as well as additional dates before and after
    for (int d = -additionalPastSearchDays; d <= additionalFutureSearchDays; ++d) {
      boolean firstDay = d == -additionalPastSearchDays;
      tripPatternForDates.addAll(
        filterActiveTripPatterns(raptorTransitData, departureDate.plusDays(d), firstDay, filter)
      );
    }

    if (LOG.isDebugEnabled()) {
      String time = DurationUtils.msToSecondsStr(System.currentTimeMillis() - start);
      long count = tripPatternForDates.size();
      LOG.debug("Prepare Transit model performed in {}, count: {}.", time, count);
    }

    return tripPatternForDates;
  }

  static List<TripPatternForDates> merge(
    ZonedDateTime searchTimeZero,
    List<TripPatternForDate> tripPatternForDates,
    TransitDataProviderFilter filter,
    TransitGroupPriorityService transitGroupPriorityService
  ) {
    Map<RoutingTripPattern, List<TripPatternForDate>> grouped = new LinkedHashMap<>();
    for (TripPatternForDate p : tripPatternForDates) {
      grouped.computeIfAbsent(p.getTripPattern(), k -> new ArrayList<>()).add(p);
    }

    List<TripPatternForDates> combinedList = new ArrayList<>(grouped.size());
    for (var entry : grouped.entrySet()) {
      final RoutingTripPattern tripPattern = entry.getKey();
      List<TripPatternForDate> patternsSorted = entry.getValue();
      TripPatternForDate[] patternsArray = patternsSorted.toArray(new TripPatternForDate[0]);
      int[] offsets = new int[patternsArray.length];
      for (int i = 0; i < patternsArray.length; i++) {
        Instant startInstant = patternsArray[i]
          .getStartOfRunningPeriod()
          .atStartOfDay(searchTimeZero.getZone())
          .toInstant();
        offsets[i] = ServiceDateUtils.secondsSinceStartOfTime(searchTimeZero, startInstant);
      }

      combinedList.add(
        new TripPatternForDates(
          tripPattern,
          patternsArray,
          offsets,
          filter.filterAvailableStops(
            tripPattern,
            tripPattern.getBoardingPossible(),
            BoardAlight.BOARD
          ),
          filter.filterAvailableStops(
            tripPattern,
            tripPattern.getAlightingPossible(),
            BoardAlight.ALIGHT
          ),
          transitGroupPriorityService.lookupTransitGroupPriorityId(tripPattern.getPattern())
        )
      );
    }
    return combinedList;
  }
}
