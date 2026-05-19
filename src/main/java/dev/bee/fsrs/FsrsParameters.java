package dev.bee.fsrs;

import java.util.Arrays;

/**
 * Immutable FSRS parameter set.
 */
public final class FsrsParameters {
    public static final int PARAMETER_COUNT = 21;

    private static final double[] LATEST_DEFAULT_TEMPLATE = {
            0.212, 1.2931, 2.3065, 8.2956, 6.4133,
            0.8334, 3.0194, 0.001, 1.8722, 0.1666,
            0.796, 1.4835, 0.0614, 0.2629, 1.6483,
            0.6014, 1.8729, 0.5425, 0.0912, 0.0658,
            0.1542
    };

    /**
     * Legacy public defaults array retained for source and binary compatibility.
     *
     * @deprecated Use {@link #latestDefaultValues()} for a defensive copy, or
     * {@link #latestDefault()} for an immutable parameter object.
     */
    @Deprecated
    public static final double[] LATEST_DEFAULT_VALUES = LATEST_DEFAULT_TEMPLATE.clone();

    private final double initialStabilityAgain;
    private final double initialStabilityHard;
    private final double initialStabilityGood;
    private final double initialStabilityEasy;
    private final double initialDifficultyBase;
    private final double initialDifficultyExponent;
    private final double difficultyDeltaScale;
    private final double difficultyMeanReversionWeight;
    private final double recallStabilityBase;
    private final double recallStabilityStabilityDecay;
    private final double recallStabilityRetrievabilitySensitivity;
    private final double forgetStabilityBase;
    private final double forgetStabilityDifficultyDecay;
    private final double forgetStabilityStabilityGrowth;
    private final double forgetStabilityRetrievabilitySensitivity;
    private final double hardPenalty;
    private final double easyBonus;
    private final double shortTermBase;
    private final double shortTermRatingOffset;
    private final double shortTermStabilityDecay;
    private final double decayMagnitude;

    private FsrsParameters(
            double initialStabilityAgain,
            double initialStabilityHard,
            double initialStabilityGood,
            double initialStabilityEasy,
            double initialDifficultyBase,
            double initialDifficultyExponent,
            double difficultyDeltaScale,
            double difficultyMeanReversionWeight,
            double recallStabilityBase,
            double recallStabilityStabilityDecay,
            double recallStabilityRetrievabilitySensitivity,
            double forgetStabilityBase,
            double forgetStabilityDifficultyDecay,
            double forgetStabilityStabilityGrowth,
            double forgetStabilityRetrievabilitySensitivity,
            double hardPenalty,
            double easyBonus,
            double shortTermBase,
            double shortTermRatingOffset,
            double shortTermStabilityDecay,
            double decayMagnitude
    ) {
        this.initialStabilityAgain = initialStabilityAgain;
        this.initialStabilityHard = initialStabilityHard;
        this.initialStabilityGood = initialStabilityGood;
        this.initialStabilityEasy = initialStabilityEasy;
        this.initialDifficultyBase = initialDifficultyBase;
        this.initialDifficultyExponent = initialDifficultyExponent;
        this.difficultyDeltaScale = difficultyDeltaScale;
        this.difficultyMeanReversionWeight = difficultyMeanReversionWeight;
        this.recallStabilityBase = recallStabilityBase;
        this.recallStabilityStabilityDecay = recallStabilityStabilityDecay;
        this.recallStabilityRetrievabilitySensitivity = recallStabilityRetrievabilitySensitivity;
        this.forgetStabilityBase = forgetStabilityBase;
        this.forgetStabilityDifficultyDecay = forgetStabilityDifficultyDecay;
        this.forgetStabilityStabilityGrowth = forgetStabilityStabilityGrowth;
        this.forgetStabilityRetrievabilitySensitivity = forgetStabilityRetrievabilitySensitivity;
        this.hardPenalty = hardPenalty;
        this.easyBonus = easyBonus;
        this.shortTermBase = shortTermBase;
        this.shortTermRatingOffset = shortTermRatingOffset;
        this.shortTermStabilityDecay = shortTermStabilityDecay;
        this.decayMagnitude = decayMagnitude;
    }

    public static FsrsParameters latestDefault() {
        return of(LATEST_DEFAULT_TEMPLATE);
    }

    public static double[] latestDefaultValues() {
        return LATEST_DEFAULT_TEMPLATE.clone();
    }

    public static FsrsParameters of(double[] values) {
        if (values == null) {
            throw new IllegalArgumentException("parameters must not be null");
        }
        if (values.length != PARAMETER_COUNT) {
            throw new IllegalArgumentException("FSRS requires exactly " + PARAMETER_COUNT + " parameters");
        }
        double[] copy = values.clone();
        for (int i = 0; i < copy.length; i++) {
            if (!Double.isFinite(copy[i])) {
                throw new IllegalArgumentException("parameter " + i + " must be finite");
            }
        }
        if (copy[20] <= 0.0) {
            throw new IllegalArgumentException("decay magnitude parameter must be positive");
        }
        return new FsrsParameters(
                copy[0],
                copy[1],
                copy[2],
                copy[3],
                copy[4],
                copy[5],
                copy[6],
                copy[7],
                copy[8],
                copy[9],
                copy[10],
                copy[11],
                copy[12],
                copy[13],
                copy[14],
                copy[15],
                copy[16],
                copy[17],
                copy[18],
                copy[19],
                copy[20]
        );
    }

    public double get(int index) {
        switch (index) {
            case 0:
                return initialStabilityAgain;
            case 1:
                return initialStabilityHard;
            case 2:
                return initialStabilityGood;
            case 3:
                return initialStabilityEasy;
            case 4:
                return initialDifficultyBase;
            case 5:
                return initialDifficultyExponent;
            case 6:
                return difficultyDeltaScale;
            case 7:
                return difficultyMeanReversionWeight;
            case 8:
                return recallStabilityBase;
            case 9:
                return recallStabilityStabilityDecay;
            case 10:
                return recallStabilityRetrievabilitySensitivity;
            case 11:
                return forgetStabilityBase;
            case 12:
                return forgetStabilityDifficultyDecay;
            case 13:
                return forgetStabilityStabilityGrowth;
            case 14:
                return forgetStabilityRetrievabilitySensitivity;
            case 15:
                return hardPenalty;
            case 16:
                return easyBonus;
            case 17:
                return shortTermBase;
            case 18:
                return shortTermRatingOffset;
            case 19:
                return shortTermStabilityDecay;
            case 20:
                return decayMagnitude;
            default:
                throw new IndexOutOfBoundsException("parameter index out of range: " + index);
        }
    }

    double initialStability(FsrsRating rating) {
        switch (rating) {
            case AGAIN:
                return initialStabilityAgain;
            case HARD:
                return initialStabilityHard;
            case GOOD:
                return initialStabilityGood;
            case EASY:
                return initialStabilityEasy;
            default:
                throw new IllegalStateException("Unknown rating: " + rating);
        }
    }

    double initialDifficultyBase() {
        return initialDifficultyBase;
    }

    double initialDifficultyExponent() {
        return initialDifficultyExponent;
    }

    double difficultyDeltaScale() {
        return difficultyDeltaScale;
    }

    double difficultyMeanReversionWeight() {
        return difficultyMeanReversionWeight;
    }

    double recallStabilityBase() {
        return recallStabilityBase;
    }

    double recallStabilityStabilityDecay() {
        return recallStabilityStabilityDecay;
    }

    double recallStabilityRetrievabilitySensitivity() {
        return recallStabilityRetrievabilitySensitivity;
    }

    double forgetStabilityBase() {
        return forgetStabilityBase;
    }

    double forgetStabilityDifficultyDecay() {
        return forgetStabilityDifficultyDecay;
    }

    double forgetStabilityStabilityGrowth() {
        return forgetStabilityStabilityGrowth;
    }

    double forgetStabilityRetrievabilitySensitivity() {
        return forgetStabilityRetrievabilitySensitivity;
    }

    double hardPenalty() {
        return hardPenalty;
    }

    double easyBonus() {
        return easyBonus;
    }

    double shortTermBase() {
        return shortTermBase;
    }

    double shortTermRatingOffset() {
        return shortTermRatingOffset;
    }

    double shortTermStabilityDecay() {
        return shortTermStabilityDecay;
    }

    public double[] toArray() {
        return new double[]{
                initialStabilityAgain,
                initialStabilityHard,
                initialStabilityGood,
                initialStabilityEasy,
                initialDifficultyBase,
                initialDifficultyExponent,
                difficultyDeltaScale,
                difficultyMeanReversionWeight,
                recallStabilityBase,
                recallStabilityStabilityDecay,
                recallStabilityRetrievabilitySensitivity,
                forgetStabilityBase,
                forgetStabilityDifficultyDecay,
                forgetStabilityStabilityGrowth,
                forgetStabilityRetrievabilitySensitivity,
                hardPenalty,
                easyBonus,
                shortTermBase,
                shortTermRatingOffset,
                shortTermStabilityDecay,
                decayMagnitude
        };
    }

    public double decayMagnitude() {
        return decayMagnitude;
    }

    public double decay() {
        return -decayMagnitude;
    }

    public double factor() {
        return Math.pow(0.9, 1.0 / decay()) - 1.0;
    }

    @Override
    public String toString() {
        return "FsrsParameters" + Arrays.toString(toArray());
    }
}
