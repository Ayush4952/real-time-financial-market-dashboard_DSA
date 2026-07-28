package com.coventry.marketdashboard;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class IndicatorResult {
    private final String symbol;
    private final int period;
    private final List<Instant> timestamps;
    private final List<Double> prices;
    private final List<Double> movingAverages;
    private final double minimumPrice;
    private final double maximumPrice;
    private final double latestMovingAverage;

    public IndicatorResult(
            String symbol,
            int period,
            List<Instant> timestamps,
            List<Double> prices,
            List<Double> movingAverages,
            double minimumPrice,
            double maximumPrice,
            double latestMovingAverage) {
        this.symbol = Objects.requireNonNull(symbol, "symbol");
        this.period = period;
        this.timestamps = immutableCopy(timestamps);
        this.prices = immutableCopy(prices);
        this.movingAverages = immutableCopy(movingAverages);
        this.minimumPrice = minimumPrice;
        this.maximumPrice = maximumPrice;
        this.latestMovingAverage = latestMovingAverage;
    }

    private static <T> List<T> immutableCopy(List<T> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }

    public String getSymbol() {
        return symbol;
    }

    public int getPeriod() {
        return period;
    }

    public List<Instant> getTimestamps() {
        return timestamps;
    }

    public List<Double> getPrices() {
        return prices;
    }

    public List<Double> getMovingAverages() {
        return movingAverages;
    }

    public double getMinimumPrice() {
        return minimumPrice;
    }

    public double getMaximumPrice() {
        return maximumPrice;
    }

    public double getLatestMovingAverage() {
        return latestMovingAverage;
    }
}
