package com.coventry.marketdashboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public final class MarketDataStore {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<String, LinkedList<StockQuote>> history = new HashMap<>();
    private final int maximumQuotesPerSymbol;

    public MarketDataStore(int maximumQuotesPerSymbol) {
        if (maximumQuotesPerSymbol < 1) {
            throw new IllegalArgumentException("maximumQuotesPerSymbol must be positive");
        }
        this.maximumQuotesPerSymbol = maximumQuotesPerSymbol;
    }

    public void append(StockQuote quote) {
        Objects.requireNonNull(quote, "quote");
        lock.writeLock().lock();
        try {
            LinkedList<StockQuote> symbolHistory = history.computeIfAbsent(quote.getSymbol(),
                    ignored -> new LinkedList<>());
            symbolHistory.addLast(quote);
            if (symbolHistory.size() > maximumQuotesPerSymbol) {
                symbolHistory.removeFirst();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Map<String, List<StockQuote>> snapshot() {
        lock.readLock().lock();
        try {
            Map<String, List<StockQuote>> copy = new HashMap<>();
            for (Map.Entry<String, LinkedList<StockQuote>> entry : history.entrySet()) {
                copy.put(
                        entry.getKey(),
                        Collections.unmodifiableList(new ArrayList<>(entry.getValue())));
            }
            return Collections.unmodifiableMap(copy);
        } finally {
            lock.readLock().unlock();
        }
    }

    public int sizeFor(String symbol) {
        lock.readLock().lock();
        try {
            List<StockQuote> quotes = history.get(symbol);
            return quotes == null ? 0 : quotes.size();
        } finally {
            lock.readLock().unlock();
        }
    }
}
