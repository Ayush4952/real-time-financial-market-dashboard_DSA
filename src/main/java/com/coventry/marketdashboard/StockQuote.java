package com.coventry.marketdashboard;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

public final class StockQuote {
    private final Instant timestamp;
    private final String symbol;
    private final double price;

    public StockQuote(Instant timestamp, String symbol, double price) {
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
        this.symbol = Objects.requireNonNull(symbol, "symbol");
        if (!Double.isFinite(price) || price <= 0.0) {
            throw new IllegalArgumentException("price must be a positive finite number");
        }
        this.price = price;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public String getSymbol() {
        return symbol;
    }

    public double getPrice() {
        return price;
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%s %s $%.2f", timestamp, symbol, price);
    }
}
