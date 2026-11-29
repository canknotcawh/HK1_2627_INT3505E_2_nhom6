package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.PreviewTraceResponse.Candidate;
import com.soa.gr6.lms.dto.PreviewTraceResponse.NullStatistics;

final class SpreadSpectrumStatistics {
    private static final double MIN_SIGMA = 1e-12;
    private static final double LOG_SQRT_TWO_PI = Math.log(2 * Math.PI) / 2;

    private SpreadSpectrumStatistics() {}

    static NullStatistics summarize(double[] samples, int hypotheses) {
        double mean = 0, squaredDeviation = 0;
        int valid = 0;
        for (double sample : samples) {
            if (!Double.isFinite(sample)) continue;
            double delta = sample - mean;
            mean += delta / ++valid;
            squaredDeviation += delta * (sample - mean);
        }
        double sigma = valid < 2 ? Double.NaN : Math.sqrt(squaredDeviation / (valid - 1));
        return new NullStatistics(valid == 0 ? null : finite(mean), finite(sigma), samples.length, valid,
                1.0 / (samples.length + 1), hypotheses);
    }

    static boolean usable(NullStatistics stats) {
        return stats.validSamples() == stats.requestedSamples() && stats.mean() != null
                && stats.standardDeviation() != null && stats.standardDeviation() > MIN_SIGMA;
    }

    static Candidate candidate(String session, double score, double[] samples, NullStatistics stats) {
        if (!Double.isFinite(score) || !usable(stats)) {
            return new Candidate(session, finite(score), null, null, null, null, null, null);
        }
        double z = (score - stats.mean()) / stats.standardDeviation();
        if (!Double.isFinite(z)) return new Candidate(session, score, null, null, null, null, null, null);
        int exceedances = 0;
        for (double sample : samples) if (sample >= score) exceedances++;
        double empirical = (1.0 + exceedances) / (samples.length + 1);
        double logNormal = logSurvival(z);
        double logAdjusted = Math.min(0, logNormal + Math.log(stats.hypotheses()));
        return new Candidate(session, score, z, empirical, Math.exp(logNormal), Math.exp(logAdjusted),
                logNormal, logAdjusted);
    }

    static double logSurvival(double z) {
        if (z < 0) return Math.log1p(-Math.exp(logSurvival(-z)));
        if (z <= 2) {
            // Integrate the normal density with its power series near the origin.
            double term = z, sum = term;
            for (int n = 1; n <= 26; n++) {
                term *= -z * z / (2 * n);
                sum += term / (2 * n + 1);
            }
            return Math.log(.5 - sum * Math.exp(-LOG_SQRT_TWO_PI));
        }
        // Mills ratio continued fraction keeps the positive tail in log space.
        double denominator = z;
        for (int n = 64; n > 0; n--) denominator = z + n / denominator;
        return -z * z / 2 - LOG_SQRT_TWO_PI - Math.log(denominator);
    }

    private static Double finite(double value) {
        return Double.isFinite(value) ? value : null;
    }
}
