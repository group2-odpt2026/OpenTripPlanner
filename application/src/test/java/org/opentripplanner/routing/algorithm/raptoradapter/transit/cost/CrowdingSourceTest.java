package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CrowdingSourceTest {

  private static final LocalDate WED = LocalDate.of(2026, 12, 23);
  private static final LocalDate SAT = LocalDate.of(2026, 12, 26);
  private static final LocalDate NEW_YEAR = LocalDate.of(2027, 1, 1);

  private static CrowdingSource source(Boolean override) {
    return new CrowdingSource(
      null,
      Map.of("A", 1.0, "B", 2.5, "C", 0.0),
      Set.of(NEW_YEAR),
      override,
      1.0
    );
  }

  @Test
  void intervalFactor() {
    assertEquals(0.5, CrowdingSource.intervalFactor(9.9));
    assertEquals(1.5, CrowdingSource.intervalFactor(10));
    assertEquals(1.5, CrowdingSource.intervalFactor(19.9));
    assertEquals(3.0, CrowdingSource.intervalFactor(20));
  }

  @Test
  void rushFactor() {
    assertEquals(4.0, CrowdingSource.rushFactor(8 * 3600, false));
    assertEquals(1.5, CrowdingSource.rushFactor(12 * 3600, false));
    assertEquals(4.0, CrowdingSource.rushFactor(19 * 3600 + 59 * 60, false));
    assertEquals(0.5, CrowdingSource.rushFactor(22 * 3600, false));
    assertEquals(2.5, CrowdingSource.rushFactor(12 * 3600, true));
    assertEquals(0.5, CrowdingSource.rushFactor(8 * 3600, true));
    // 24時を超えた時刻（翌日の1時）
    assertEquals(0.5, CrowdingSource.rushFactor(25 * 3600, false));
  }

  @Test
  void holidayFromDate() {
    var s = source(null);
    assertFalse(s.isHoliday(WED));
    assertTrue(s.isHoliday(SAT));
    assertTrue(s.isHoliday(NEW_YEAR));
    assertFalse(s.isHoliday(null));
  }

  @Test
  void holidayOverride() {
    assertTrue(source(Boolean.TRUE).isHoliday(WED));
    assertFalse(source(Boolean.FALSE).isHoliday(SAT));
  }

  @Test
  void serviceDayAfterMidnight() {
    assertEquals(WED, CrowdingSource.serviceDayOf(WED, 23 * 3600));
    assertEquals(WED.plusDays(1), CrowdingSource.serviceDayOf(WED, 24 * 3600 + 60));
    assertEquals(WED.minusDays(1), CrowdingSource.serviceDayOf(WED, -60));
    assertNull(CrowdingSource.serviceDayOf(null, 0));
  }

  @Test
  void spotIsAverageOfRiddenStops() {
    var s = source(null);
    String[] stops = { "A", "B", "C", "X" };
    // B, C の2つ：(2.5 + 0) / 2
    assertEquals(1.25, s.spotFactor(stops, 1, 2), 1e-9);
    // 全部（X は値なし → 0）：(1 + 2.5 + 0 + 0) / 4
    assertEquals(0.875, s.spotFactor(stops, 0, 3), 1e-9);
  }
}
