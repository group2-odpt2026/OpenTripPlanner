package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import java.time.LocalDate;
import javax.annotation.Nullable;
import org.opentripplanner.raptor.api.model.DominanceFunction;
import org.opentripplanner.raptor.api.request.RaptorC2Calculator;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;

/**
 * c2 に「酔い」と「混雑」を別々に入れて、探索中にそれぞれで比べられるようにする。
 * <pre>
 * c2 = [ 酔いの合計（上位16ビット） | 混雑の合計（下位16ビット） ]
 * </pre>
 * <ul>
 *   <li>酔い：降りるたびに、その区間の酔いの点数 S を sicknessStep で丸めて足す</li>
 *   <li>混雑：降りるたびに、混雑の量（S_crowd × √乗車分）を crowdingStep で丸めて足す</li>
 *   <li>比べ方：酔いが少ない、または混雑が少ないなら「勝ち」＝候補として残す</li>
 * </ul>
 * それぞれ 65535 で頭打ちにする。
 */
public final class BurdenC2Calculator implements RaptorC2Calculator {

  private static final int MAX = 0xFFFF;

  /** 酔いが少ない、または混雑が少ないなら、左が勝ち */
  private static final DominanceFunction DOMINANCE = (l, r) ->
    l >>> 16 < r >>> 16 || (l & MAX) < (r & MAX);

  @Nullable
  private final SicknessData sickness;

  @Nullable
  private final CrowdingSource crowding;

  private final double sicknessStep;
  private final double crowdingStep;

  /** 検索の基準日（混雑の平日／土日祝の判定に使う）。null なら平日 */
  @Nullable
  private final LocalDate searchDate;

  public BurdenC2Calculator(
    @Nullable SicknessData sickness,
    @Nullable CrowdingSource crowding,
    double sicknessStep,
    double crowdingStep,
    @Nullable LocalDate searchDate
  ) {
    this.sickness = sickness;
    this.crowding = crowding;
    this.sicknessStep = sicknessStep;
    this.crowdingStep = crowdingStep;
    this.searchDate = searchDate;
  }

  /** 起動時の設定（{@link BurdenConfig}）から作る */
  public static BurdenC2Calculator fromConfig(@Nullable LocalDate searchDate) {
    var config = BurdenConfig.get();
    return new BurdenC2Calculator(
      SicknessData.instance(),
      config.crowdingSource(),
      config.sicknessStep(),
      config.crowdingStep(),
      searchDate
    );
  }

  @Override
  public int alightC2(int c2, RaptorTripSchedule trip, int boardStopPos, int alightStopIndex) {
    var pattern = trip.pattern();
    int alightPos = pattern.findAlightStopPositionAfter(boardStopPos, alightStopIndex);
    if (alightPos < 0) {
      return c2;
    }
    int rideSec = trip.arrival(alightPos) - trip.departure(boardStopPos);

    double sickness = sicknessScore(trip, boardStopPos, alightPos, rideSec);
    int s = (c2 >>> 16) + (int) Math.round(sickness / sicknessStep);
    int c = c2 & MAX;
    if (crowding != null) {
      double units = crowding.units(trip, boardStopPos, alightPos, searchDate);
      c += (int) Math.round(units / crowdingStep);
    }
    return (Math.min(s, MAX) << 16) | Math.min(c, MAX);
  }

  @Override
  public DominanceFunction dominanceFunction() {
    return DOMINANCE;
  }

  private double sicknessScore(RaptorTripSchedule trip, int board, int alight, int rideSec) {
    if (sickness == null || !(trip instanceof TripSchedule schedule)) {
      return 0;
    }
    var cum = sickness.forTrip(schedule.getOriginalTripTimes().getTrip().getId().getId());
    if (cum == null || cum.numberOfStops() != trip.pattern().numberOfStopsInPattern()) {
      return 0;
    }
    return SicknessCostCalculator.score(cum, board, alight, rideSec);
  }

  /** c2 から酔いの合計を取り出す（確認・表示用） */
  public static int sicknessOf(int c2) {
    return c2 >>> 16;
  }

  /** c2 から混雑の合計を取り出す（確認・表示用） */
  public static int crowdingOf(int c2) {
    return c2 & MAX;
  }
}
