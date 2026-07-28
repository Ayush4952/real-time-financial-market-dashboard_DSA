package com.coventry.marketdashboard;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

public final class IndicatorCalculator {
    private IndicatorCalculator() {
    }

    public static IndicatorResult calculateSimpleMovingAverage(
            String symbol,
            List<StockQuote> quotes,
            int period,
            BooleanSupplier cancellationRequested,
            IntConsumer progressListener,
            boolean simulateHeavyWork) {
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(quotes, "quotes");
        Objects.requireNonNull(cancellationRequested, "cancellationRequested");
        Objects.requireNonNull(progressListener, "progressListener");

        if (period < 2) {
            throw new IllegalArgumentException("Moving-average period must be at least 2.");
        }
        if (quotes.size() < period) {
            throw new IllegalArgumentException(
                    symbol + " needs at least " + period + " quotes; only " + quotes.size() + " available.");
        }

        List<Instant> timestamps = new ArrayList<>(quotes.size());
        List<Double> prices = new ArrayList<>(quotes.size());
        List<Double> averages = new ArrayList<>(quotes.size());
        double rollingSum = 0.0;
        double minimum = Double.POSITIVE_INFINITY;
        double maximum = Double.NEGATIVE_INFINITY;

        for (int index = 0; index < quotes.size(); index++) {
            checkCancellation(cancellationRequested);
            StockQuote quote = quotes.get(index);
            double price = quote.getPrice();
            timestamps.add(quote.getTimestamp());
            prices.add(price);
            rollingSum += price;
            minimum = Math.min(minimum, price);
            maximum = Math.max(maximum, price);

            if (index >= period) {
                rollingSum -= quotes.get(index - period).getPrice();
            }
            averages.add(index >= period - 1 ? rollingSum / period : Double.NaN);

            if (index % Math.max(1, quotes.size() / 10) == 0) {
                progressListener.accept(Math.min(70, (index + 1) * 70 / quotes.size()));
            }
        }

        if (simulateHeavyWork) {
            simulateExpensiveAnalysis(cancellationRequested, progressListener);
        }

        double latestAverage = averages.get(averages.size() - 1);
        progressListener.accept(100);
        return new IndicatorResult(
                symbol,
                period,
                timestamps,
                prices,
                averages,
                minimum,
                maximum,
                latestAverage);
    }

    private static void simulateExpensiveAnalysis(
            BooleanSupplier cancellationRequested,
            IntConsumer progressListener) {
        for (int step = 1; step <= 15; step++) {
            checkCancellation(cancellationRequested);
            try {
                Thread.sleep(80);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new CancellationException("Indicator calculation was interrupted.");
            }
            progressListener.accept(70 + step * 2);
        }
    }

    private static void checkCancellation(BooleanSupplier cancellationRequested) {
        if (Thread.currentThread().isInterrupted() || cancellationRequested.getAsBoolean()) {
            throw new CancellationException("Indicator calculation was cancelled.");
        }
    }
}
