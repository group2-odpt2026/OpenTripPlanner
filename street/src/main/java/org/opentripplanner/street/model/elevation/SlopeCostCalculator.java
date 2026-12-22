package org.opentripplanner.street.model.elevation;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.CoordinateSequence;

/**
 * Computes slope-related cost factors for an edge from its elevation profile.
 */
public class SlopeCostCalculator {

  private static final double ENERGY_PER_METER_ON_FLAT = 1;

  private static final double ENERGY_SLOPE_FACTOR = 4000;

  private static final double MAX_SLOPE_WALK_EFFECTIVE_LENGTH_FACTOR = 3;

  private static final ToblersHikingFunction TOBLER_WALKING_FUNCTION = new ToblersHikingFunction(
    MAX_SLOPE_WALK_EFFECTIVE_LENGTH_FACTOR
  );

  private static final double MAX_ABS_SLOPE = 1.0;

  public static SlopeCosts getSlopeCosts(CoordinateSequence elev) {
    return getSlopeCosts(elev, 0.0);
  }

  public static SlopeCosts getSlopeCosts(CoordinateSequence elev, double slopeWeight) {
    double normalizedWeight = Double.isFinite(slopeWeight) && slopeWeight > 0.0 ? slopeWeight : 0.0;
    Coordinate[] coordinates = elev.toCoordinateArray();
    boolean flattened = false;
    double maxSlope = 0;
    double slopeSpeedEffectiveLength = 0;
    double slopeWorkCost = 0;
    double slopeSafetyCost = 0;
    double effectiveWalkLength = 0;
    double[] lengths = getLengthsFromElevation(elev);
    double trueLength = lengths[0];
    double flatLength = lengths[1];
    if (flatLength < 1e-3) {
      return new SlopeCosts(1.0, 1.0, 0.0, 0.0, 1.0, false, 1.0);
    }
    double lengthMultiplier = trueLength / flatLength;
    for (int i = 0; i < coordinates.length - 1; ++i) {
      double run = coordinates[i + 1].x - coordinates[i].x;
      double rise = coordinates[i + 1].y - coordinates[i].y;
      if (run == 0) {
        continue;
      }
      double slope = rise / run;
      if (slope > MAX_ABS_SLOPE || slope < -MAX_ABS_SLOPE) {
        slope = 0;
        flattened = true;
      }
      if (maxSlope < Math.abs(slope)) {
        maxSlope = Math.abs(slope);
      }

      double slope_or_zero = Math.max(slope, 0);
      double hypotenuse = Math.sqrt(rise * rise + run * run);
      double energy =
        hypotenuse *
        (ENERGY_PER_METER_ON_FLAT +
          ENERGY_SLOPE_FACTOR * slope_or_zero * slope_or_zero * slope_or_zero);
      slopeWorkCost += energy;
      double slopeSpeedCoef = BicycleSlopeSpeedFunction.coefficient(slope, coordinates[i].y);
      slopeSpeedEffectiveLength += run / slopeSpeedCoef;
      double safetyCost = hypotenuse * (slopeSpeedCoef - 1) * 0.25;
      if (safetyCost > 0) {
        slopeSafetyCost += safetyCost;
      }

      if (normalizedWeight > 0.0) {
        double slopeMultiplier = calculateSlopeMultiplier(run, rise);
        double slopeScore = (slopeMultiplier - 1.0) * run;
        double weight = run + normalizedWeight * slopeScore;
        effectiveWalkLength += weight;
      } else {
        effectiveWalkLength += run;
      }
    }
    return new SlopeCosts(
      slopeSpeedEffectiveLength / flatLength,
      slopeWorkCost / flatLength,
      slopeSafetyCost,
      maxSlope,
      lengthMultiplier,
      flattened,
      effectiveWalkLength / flatLength
    );
  }

  static double calculateEffectiveWalkLength(double run, double rise) {
    return run * TOBLER_WALKING_FUNCTION.calculateHorizontalWalkingDistanceMultiplier(run, rise);
  }

  static double calculateSlopeMultiplier(double run, double rise) {
    if (run <= 0.0) {
      return 1.0;
    }
    double g = rise / run;
    double k = Math.exp(3.5 * (Math.abs(g + 0.05) - 0.05));
    return Math.min(k, MAX_SLOPE_WALK_EFFECTIVE_LENGTH_FACTOR);
  }

  private static double[] getLengthsFromElevation(CoordinateSequence elev) {
    double trueLength = 0;
    double flatLength = 0;
    double lastX = elev.getX(0);
    double lastY = elev.getY(0);
    for (int i = 1; i < elev.size(); ++i) {
      Coordinate c = elev.getCoordinate(i);
      double x = c.x - lastX;
      double y = c.y - lastY;
      trueLength += Math.sqrt(x * x + y * y);
      flatLength += x;
      lastX = c.x;
      lastY = c.y;
    }
    return new double[] { trueLength, flatLength };
  }
}
