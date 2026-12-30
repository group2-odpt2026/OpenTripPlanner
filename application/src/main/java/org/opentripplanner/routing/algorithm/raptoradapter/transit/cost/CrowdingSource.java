package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 混雑の量を返す。チームの混雑の評価式に合わせている：
 * <pre>
 * S_crowd = (W_rush + W_interval + W_spot) × M_weather
 * 混雑の量 = S_crowd × √乗車分
 * </pre>
 * <ul>
 *   <li>W_rush：乗る時刻と、その日が平日か土日祝かで決める。
 *       平日：朝夕ラッシュ（7〜8時台・17〜19時台）4.0、日中（9〜16時台）1.5、それ以外 0.5。
 *       土日祝：10〜18時台 2.5、それ以外 0.5。
 *       祝日は syukujitsu.csv（内閣府の「国民の祝日」CSV）から読む</li>
 *   <li>W_interval：その便の運行間隔（trip_pattern.csv の headway_min）。
 *       10分未満 0.5、10〜19分 1.5、20分以上 3.0</li>
 *   <li>W_spot：stop_spot_scores.json（バス停ID → 値）の、
 *       <b>乗ったバス停から降りたバス停まで</b>の平均。乗る区間によって変わる</li>
 *   <li>M_weather：{@code -Dcrowding.weather}（初期値 1.0）。測定の結果がぶれないよう、
 *       ここではネットから天気を取りに行かない</li>
 * </ul>
 * ファイルは {@code -Dcrowding.dir}（無ければ {@code -Dsickness.dir}）から読む。
 * {@code -Dcrowding.holiday=true|false} を付けると、日付によらず土日祝／平日の表に固定する。
 */
public final class CrowdingSource {

  private static final Logger LOG = LoggerFactory.getLogger(CrowdingSource.class);
  private static final int SECONDS_PER_DAY = 24 * 3600;
  /** 表に運行間隔が無い便（始発など）に使う値（分） */
  static final double DEFAULT_HEADWAY_MIN = 30.0;
  /** -Dcrowding.spot=trip なら、W_spot を便の全バス停の平均にする（以前の crowding_trips.csv と同じ） */
  private static final boolean SPOT_WHOLE_TRIP = "trip".equalsIgnoreCase(
    System.getProperty("crowding.spot", "ride")
  );

  private final SicknessData routes;
  private final Map<String, Double> spotByStopId;
  private final Set<LocalDate> holidays;

  @Nullable
  private final Boolean holidayOverride;

  private final double weather;

  CrowdingSource(
    SicknessData routes,
    Map<String, Double> spotByStopId,
    Set<LocalDate> holidays,
    @Nullable Boolean holidayOverride,
    double weather
  ) {
    this.routes = routes;
    this.spotByStopId = spotByStopId;
    this.holidays = holidays;
    this.holidayOverride = holidayOverride;
    this.weather = weather;
  }

  /** 起動時の設定から作る。経路の表（hops.csv・trip_pattern.csv）が無ければ null */
  @Nullable
  public static CrowdingSource fromSystemProperties() {
    SicknessData routes = SicknessData.instance();
    if (routes == null) {
      LOG.warn("経路の表（sickness.dir）が無いので、混雑は計算しません");
      return null;
    }
    String dir = System.getProperty("crowding.dir", System.getProperty("sickness.dir"));
    Map<String, Double> spot = loadSpot(Path.of(dir, "stop_spot_scores.json"));
    Set<LocalDate> holidays = loadHolidays(Path.of(dir, "syukujitsu.csv"));

    String h = System.getProperty("crowding.holiday", "auto").trim();
    Boolean holidayOverride = h.equalsIgnoreCase("true")
      ? Boolean.TRUE
      : h.equalsIgnoreCase("false")
        ? Boolean.FALSE
        : null;

    double weather = 1.0;
    try {
      weather = Double.parseDouble(System.getProperty("crowding.weather", "1.0"));
    } catch (NumberFormatException e) {
      LOG.warn("crowding.weather の値が数字ではありません");
    }
    if (!routes.hasHeadway()) {
      LOG.warn(
        "trip_pattern.csv に headway_min 列が無いので、W_interval はすべて {}分として計算します",
        DEFAULT_HEADWAY_MIN
      );
    }
    LOG.info(
      "混雑の設定: バス停の値 {} か所, 祝日 {} 日, 土日祝の判定={}, 天気倍率={}",
      spot.size(),
      holidays.size(),
      holidayOverride == null ? "日付から" : holidayOverride ? "いつも土日祝" : "いつも平日",
      weather
    );
    return new CrowdingSource(routes, spot, holidays, holidayOverride, weather);
  }

  /**
   * 混雑の量（S_crowd × √乗車分）。表に無い便は 0。
   *
   * @param boardPos 乗ったバス停の、パターン内の位置
   * @param alightPos 降りたバス停の、パターン内の位置
   * @param searchDate 検索の基準日（RAPTOR の時刻 0 の日）。null なら平日として扱う
   */
  public double units(
    RaptorTripSchedule trip,
    int boardPos,
    int alightPos,
    @Nullable LocalDate searchDate
  ) {
    if (!(trip instanceof TripSchedule ts) || alightPos <= boardPos) {
      return 0;
    }
    String tripId = ts.getOriginalTripTimes().getTrip().getId().getId();
    var cum = routes.forTrip(tripId);
    if (cum == null || cum.numberOfStops() != trip.pattern().numberOfStopsInPattern()) {
      return 0;
    }
    int boardTime = trip.departure(boardPos);
    int rideSec = trip.arrival(alightPos) - boardTime;

    Double headway = routes.headwayMin(tripId);
    double wInterval = intervalFactor(headway == null ? DEFAULT_HEADWAY_MIN : headway);
    double wSpot = SPOT_WHOLE_TRIP
      ? spotFactor(cum.stopIds(), 0, cum.numberOfStops() - 1)
      : spotFactor(cum.stopIds(), boardPos, alightPos);
    boolean holiday = isHoliday(serviceDayOf(searchDate, boardTime));

    double sCrowd = (rushFactor(boardTime, holiday) + wInterval + wSpot) * weather;
    return sCrowd * Math.sqrt(Math.max(0, rideSec) / 60.0);
  }

  /** 乗ったバス停から降りたバス停まで（両端を含む）の W_spot の平均。値の無いバス停は 0 */
  double spotFactor(String[] stopIds, int boardPos, int alightPos) {
    double sum = 0;
    for (int i = boardPos; i <= alightPos; i++) {
      String id = stopIds[i];
      if (id != null) {
        sum += spotByStopId.getOrDefault(id, 0.0);
      }
    }
    return sum / (alightPos - boardPos + 1);
  }

  static double intervalFactor(double headwayMin) {
    if (headwayMin < 10) {
      return 0.5;
    }
    if (headwayMin < 20) {
      return 1.5;
    }
    return 3.0;
  }

  static double rushFactor(int boardTimeSec, boolean holiday) {
    int hour = Math.floorMod(boardTimeSec / 3600, 24);
    if (holiday) {
      return hour >= 10 && hour <= 18 ? 2.5 : 0.5;
    }
    if ((hour >= 7 && hour <= 8) || (hour >= 17 && hour <= 19)) {
      return 4.0;
    }
    if (hour >= 9 && hour <= 16) {
      return 1.5;
    }
    return 0.5;
  }

  /** RAPTOR の時刻は検索日の0時からの秒なので、24時を超えたら次の日として数える */
  @Nullable
  static LocalDate serviceDayOf(@Nullable LocalDate searchDate, int timeSec) {
    return searchDate == null ? null : searchDate.plusDays(Math.floorDiv(timeSec, SECONDS_PER_DAY));
  }

  boolean isHoliday(@Nullable LocalDate day) {
    if (holidayOverride != null) {
      return holidayOverride;
    }
    if (day == null) {
      return false;
    }
    DayOfWeek w = day.getDayOfWeek();
    return w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY || holidays.contains(day);
  }

  private static Map<String, Double> loadSpot(Path json) {
    if (!Files.exists(json)) {
      LOG.info("{} が無いので、W_spot は 0 として計算します", json);
      return Map.of();
    }
    Map<String, Double> map = new HashMap<>();
    try {
      JsonNode root = new ObjectMapper().readTree(json.toFile());
      root.fields().forEachRemaining(e -> map.put(e.getKey(), e.getValue().asDouble(0)));
    } catch (IOException | RuntimeException e) {
      LOG.warn("{} を読めませんでした: {}", json, e.toString());
      return Map.of();
    }
    return map;
  }

  /** 内閣府の CSV（Shift_JIS、「2026/1/1,元日」の形）。1行目は見出し */
  private static Set<LocalDate> loadHolidays(Path csv) {
    if (!Files.exists(csv)) {
      LOG.info("{} が無いので、祝日は数えません（土日だけを休日とします）", csv);
      return Set.of();
    }
    Set<LocalDate> set = new HashSet<>();
    var fmt = DateTimeFormatter.ofPattern("yyyy/M/d");
    try (BufferedReader r = Files.newBufferedReader(csv, Charset.forName("Shift_JIS"))) {
      String line;
      while ((line = r.readLine()) != null) {
        String date = line.split(",")[0].trim();
        if (date.isEmpty() || !Character.isDigit(date.charAt(0))) {
          continue;
        }
        set.add(LocalDate.parse(date, fmt));
      }
    } catch (IOException | RuntimeException e) {
      LOG.warn("{} を読めませんでした: {}", csv, e.toString());
      return Set.of();
    }
    return set;
  }
}
