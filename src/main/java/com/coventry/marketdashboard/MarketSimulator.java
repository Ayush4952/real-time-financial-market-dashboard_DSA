package com.coventry.marketdashboard;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;

public final class MarketSimulator implements Runnable {
    private final BlockingQueue<StockQuote> quoteQueue;
    private final AtomicBoolean running;
    private final AtomicInteger delayMilliseconds;
    private final LongAdder droppedQuoteCount;
    private final Consumer<Throwable> errorHandler;
    private final Random random;
    private final Map<String, Double> currentPrices = new LinkedHashMap<>();

    public MarketSimulator(
            BlockingQueue<StockQuote> quoteQueue,
            AtomicBoolean running,
            AtomicInteger delayMilliseconds,
            LongAdder droppedQuoteCount,
            Consumer<Throwable> errorHandler) {
        this(quoteQueue, running, delayMilliseconds, droppedQuoteCount, errorHandler, new Random());
    }

    MarketSimulator(
            BlockingQueue<StockQuote> quoteQueue,
            AtomicBoolean running,
            AtomicInteger delayMilliseconds,
            LongAdder droppedQuoteCount,
            Consumer<Throwable> errorHandler,
            Random random) {
        this.quoteQueue = Objects.requireNonNull(quoteQueue, "quoteQueue");
        this.running = Objects.requireNonNull(running, "running");
        this.delayMilliseconds = Objects.requireNonNull(delayMilliseconds, "delayMilliseconds");
        this.droppedQuoteCount = Objects.requireNonNull(droppedQuoteCount, "droppedQuoteCount");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        this.random = Objects.requireNonNull(random, "random");
        currentPrices.put("AAPL", 195.00);
        currentPrices.put("GOOG", 175.00);
        currentPrices.put("MSFT", 425.00);
    }

    @Override
    public void run() {
        String[] symbols = currentPrices.keySet().toArray(new String[0]);
        try {
            while (running.get() && !Thread.currentThread().isInterrupted()) {
                String symbol = symbols[random.nextInt(symbols.length)];
                double previousPrice = currentPrices.get(symbol);
                double percentageChange = (random.nextGaussian() * 0.0025) + 0.00005;
                double nextPrice = Math.max(1.0, previousPrice * (1.0 + percentageChange));
                currentPrices.put(symbol, nextPrice);

                StockQuote quote = new StockQuote(Instant.now(), symbol, nextPrice);
                if (!quoteQueue.offer(quote)) {
                    droppedQuoteCount.increment();
                }

                Thread.sleep(Math.max(25, delayMilliseconds.get()));
            }
        } catch (InterruptedException expectedDuringShutdown) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException unexpectedFailure) {
            running.set(false);
            errorHandler.accept(unexpectedFailure);
        }
    }
}
