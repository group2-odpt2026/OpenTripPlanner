package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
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
 *   <li>W_rush：乗る時刻から決める（平日の朝夕ラッシュ 4.0、日中 1.5、それ以外 0.5。
 *       {@code -Dcrowding.holiday=true} なら土日祝の表：10〜18時台 2.5、それ以外 0.5）</li>
 *   <li>W_interval, W_spot：便ごとの値を crowding_trips.csv（trip_id, w_interval, w_spot）から読む。
 *       ファイルが無ければ 0</li>
 *   <li>M_weather：{@code -Dcrowding.weather}（初期値 1.0）。測定の結果がぶれないよう、
 *       ここではネットから天気を取りに行かない</li>
 * </ul>
 */
public final class CrowdingSource {

  private static final Logger LOG = LoggerFactory.getLogger(CrowdingSource.class);

  private record TripValues(double wInterval, double wSpot) {}

  private final Map<String, TripValues> byTripId;
  private final boolean holiday;
  private final double weather;

  private CrowdingSource(Map<String, TripValues> byTripId, boolean holiday, double weather) {
    this.byTripId = byTripId;
    this.holiday = holiday;
    this.weather = weather;
  }

  /** 起動時の設定から作る。crowding.dir（無ければ sickness.dir）の crowding_trips.csv を読む */
  public static CrowdingSource fromSystemProperties() {
    String dir = System.getProperty("crowding.dir", System.getProperty("sickness.dir"));
    Map<String, TripValues> map = dir == null ? Map.of() : load(Path.of(dir, "crowding_trips.csv"));
    boolean holiday = Boolean.parseBoolean(System.getProperty("crowding.holiday", "false"));
    double weather = 1.0;
    try {
      weather = Double.parseDouble(System.getProperty("crowding.weather", "1.0"));
    } catch (NumberFormatException e) {
      LOG.warn("crowding.weather の値が数字ではありません");
    }
    LOG.info(
      "混雑の設定: 便ごとの値 {} 本, 休日の表={}, 天気倍率={}",
      map.size(),
      holiday,
      weather
    );
    return new CrowdingSource(map, holiday, weather);
  }

  /**
   * 混雑の量（S_crowd × √乗車分）。
   *
   * @param boardTimeSec 乗った時刻（その日の0時からの秒）
   * @param rideSec 乗っていた秒数
   */
  public double units(RaptorTripSchedule trip, int boardTimeSec, int rideSec) {
    double wInterval = 0;
    double wSpot = 0;
    if (!byTripId.isEmpty() && trip instanceof TripSchedule ts) {
      TripValues v = byTripId.get(ts.getOriginalTripTimes().getTrip().getId().getId());
      if (v != null) {
        wInterval = v.wInterval();
        wSpot = v.wSpot();
      }
    }
    double sCrowd = (rushFactor(boardTimeSec) + wInterval + wSpot) * weather;
    return sCrowd * Math.sqrt(Math.max(0, rideSec) / 60.0);
  }

  double rushFactor(int boardTimeSec) {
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

  private static Map<String, TripValues> load(Path csv) {
    if (!Files.exists(csv)) {
      LOG.info("{} が無いので、W_interval と W_spot は 0 として計算します", csv);
      return Map.of();
    }
    Map<String, TripValues> map = new HashMap<>();
    try (BufferedReader r = Files.newBufferedReader(csv, StandardCharsets.UTF_8)) {
      String[] header = r.readLine().replace("\uFEFF", "").split(",");
      int iTrip = col(header, "trip_id");
      int iInt = col(header, "w_interval");
      int iSpot = col(header, "w_spot");
      String line;
      while ((line = r.readLine()) != null) {
        if (line.isBlank()) {
          continue;
        }
        String[] c = line.split(",");
        map.put(
          c[iTrip].trim(),
          new TripValues(Double.parseDouble(c[iInt]), Double.parseDouble(c[iSpot]))
        );
      }
    } catch (IOException | RuntimeException e) {
      LOG.warn("{} を読めませんでした: {}", csv, e.toString());
      return Map.of();
    }
    return map;
  }

  private static int col(String[] header, String name) {
    for (int i = 0; i < header.length; i++) {
      if (header[i].trim().equals(name)) {
        return i;
      }
    }
    throw new IllegalArgumentException("列がありません: " + name);
  }
}
