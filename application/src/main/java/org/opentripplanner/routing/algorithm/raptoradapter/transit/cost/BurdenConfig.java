package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 負担（酔い・混雑）の扱い方の設定。起動時の -D オプションで指定する。
 * <ul>
 *   <li>{@code -Dburden.mode=c1}（初期値）：酔い・混雑を c1（一般コスト）に足すだけ</li>
 *   <li>{@code -Dburden.mode=pareto}：c1 に足したうえで、c2 にも酔い・混雑を別々に入れ、
 *       探索中に「酔いで勝つ、または混雑で勝つ」候補も残す</li>
 *   <li>{@code -Dburden.sicknessStep=1}：c2 に入れるとき、酔いの点数を何点刻みに丸めるか</li>
 *   <li>{@code -Dburden.crowdingStep=1}：c2 に入れるとき、混雑の量（S_crowd×√乗車分）を何刻みに丸めるか</li>
 *   <li>{@code -Dburden.crowding=off|on}：混雑を計算するか。式は {@link CrowdingSource}</li>
 *   <li>{@code -Dburden.crowdingSeconds=25}：混雑の量1を、c1 で何秒とみなすか（チームの β_crowd）</li>
 * </ul>
 */
public final class BurdenConfig {

  private static final Logger LOG = LoggerFactory.getLogger(BurdenConfig.class);

  public enum Mode {
    C1,
    PARETO,
  }

  public enum Crowding {
    OFF,
    ON,
  }

  private static final BurdenConfig INSTANCE = new BurdenConfig();

  private final Mode mode;
  private final double sicknessStep;
  private final double crowdingStep;
  private final Crowding crowding;
  private final double crowdingSeconds;

  private BurdenConfig() {
    this.mode = "pareto".equalsIgnoreCase(System.getProperty("burden.mode", "c1"))
      ? Mode.PARETO
      : Mode.C1;
    this.sicknessStep = positive("burden.sicknessStep", 1.0);
    this.crowdingStep = positive("burden.crowdingStep", 1.0);
    this.crowding = "on".equalsIgnoreCase(System.getProperty("burden.crowding", "off"))
      ? Crowding.ON
      : Crowding.OFF;
    this.crowdingSeconds = positive("burden.crowdingSeconds", 25.0);
    LOG.info(
      "負担の設定: mode={}, sicknessStep={}, crowdingStep={}, crowding={}, crowdingSeconds={}",
      mode,
      sicknessStep,
      crowdingStep,
      crowding,
      crowdingSeconds
    );
  }

  public static BurdenConfig get() {
    return INSTANCE;
  }

  public boolean isPareto() {
    return mode == Mode.PARETO;
  }

  public double sicknessStep() {
    return sicknessStep;
  }

  public double crowdingStep() {
    return crowdingStep;
  }

  public boolean isCrowdingEnabled() {
    return crowding != Crowding.OFF;
  }

  public double crowdingSeconds() {
    return crowdingSeconds;
  }

  private static volatile CrowdingSource crowdingSource;
  private static volatile boolean crowdingInitialized = false;

  /** 混雑の計算（ON のときだけ。1回だけ作って使い回す。表が無ければ null） */
  @Nullable
  public CrowdingSource crowdingSource() {
    if (!isCrowdingEnabled()) {
      return null;
    }
    if (!crowdingInitialized) {
      synchronized (BurdenConfig.class) {
        if (!crowdingInitialized) {
          crowdingSource = CrowdingSource.fromSystemProperties();
          crowdingInitialized = true;
        }
      }
    }
    return crowdingSource;
  }

  private static double positive(String key, double defaultValue) {
    String text = System.getProperty(key);
    if (text == null) {
      return defaultValue;
    }
    try {
      double v = Double.parseDouble(text);
      return v > 0 ? v : defaultValue;
    } catch (NumberFormatException e) {
      LOG.warn("{} の値が数字ではありません: {}", key, text);
      return defaultValue;
    }
  }
}
