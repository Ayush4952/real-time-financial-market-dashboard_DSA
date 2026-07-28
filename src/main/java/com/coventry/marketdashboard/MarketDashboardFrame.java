package com.coventry.marketdashboard;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.text.ParseException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.plaf.basic.BasicButtonUI;

/**
 * Main GUI and application coordinator.
 *
 * <p>Thread ownership is explicit: producer and consumer work happens on
 * dedicated executors, calculations use a configurable pool, and every Swing
 * mutation is marshalled to the Event Dispatch Thread (EDT).</p>
 */
public final class MarketDashboardFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final Color BACKGROUND = new Color(245, 247, 251);
    private static final Color SURFACE = Color.WHITE;
    private static final Color NAVY = new Color(18, 31, 54);
    private static final Color MUTED = new Color(95, 108, 130);
    private static final Color BLUE = new Color(36, 101, 230);
    private static final Color GREEN = new Color(25, 151, 91);
    private static final Color RED = new Color(202, 55, 72);
    private static final Color AMBER = new Color(196, 120, 20);
    private static final List<String> SYMBOLS =
            Collections.unmodifiableList(Arrays.asList("AAPL", "GOOG", "MSFT"));
    private static final DateTimeFormatter COMPLETION_TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final transient BlockingQueue<StockQuote> quoteQueue = new ArrayBlockingQueue<>(250);
    private final transient MarketDataStore historicalData = new MarketDataStore(2_500);
    private final QuoteTableModel quoteTableModel = new QuoteTableModel(500);
    private final AtomicBoolean feedRunning = new AtomicBoolean(false);
    private final AtomicBoolean calculationRunning = new AtomicBoolean(false);
    private final AtomicBoolean applicationClosing = new AtomicBoolean(false);
    private final AtomicInteger feedDelayMilliseconds = new AtomicInteger(350);
    private final LongAdder droppedQuoteCount = new LongAdder();

    private transient ExecutorService producerExecutor;
    private transient ExecutorService consumerExecutor;
    private transient ThreadPoolExecutor indicatorExecutor;

    private final transient Map<String, IndicatorResult> latestIndicatorResults = new LinkedHashMap<>();
    private final transient Map<String, JLabel> latestPriceLabels = new LinkedHashMap<>();
    private final AtomicReference<AtomicBoolean> activeCalculationCancellation =
            new AtomicReference<>(new AtomicBoolean(false));
    private final transient List<CompletableFuture<IndicatorResult>> activeCalculationFutures =
            Collections.synchronizedList(new ArrayList<>());

    private transient Future<?> producerFuture;
    private transient Future<?> consumerFuture;

    private final JButton startButton = new JButton("Start Data Feed");
    private final JButton stopButton = new JButton("Stop Data Feed");
    private final JButton calculateButton = new JButton("Calculate Indicators");
    private final JSlider speedSlider = new JSlider(25, 1_500, 350);
    private final JLabel speedValueLabel = new JLabel();
    private final JSpinner periodSpinner = new JSpinner(new SpinnerNumberModel(10, 2, 200, 1));
    private final JSpinner workerSpinner = new JSpinner(new SpinnerNumberModel(2, 1, 4, 1));
    private final JComboBox<String> symbolSelector = new JComboBox<>(SYMBOLS.toArray(new String[0]));
    private final JTable quoteTable = new JTable(quoteTableModel);
    private final MarketChartPanel chartPanel = new MarketChartPanel();
    private final JTextArea indicatorSummary = new JTextArea(4, 30);
    private final JLabel statusLabel = new JLabel("Idle — ready to start");
    private final JLabel queueStatusLabel = new JLabel("Queue 0/250  •  Dropped 0");
    private final JProgressBar progressBar = new JProgressBar(0, 100);
    private final Timer metricsTimer;

    public MarketDashboardFrame() {
        super("Real-time Financial Market Dashboard");
        configureWindow();
        buildInterface();
        wireActions();

        metricsTimer = new Timer(500, event -> refreshMetrics());
        metricsTimer.start();
    }

    private void configureWindow() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1_050, 700));
        setSize(1_280, 820);
        setLocationByPlatform(true);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                shutdownApplication();
            }
        });
    }

    private void buildInterface() {
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(BACKGROUND);
        root.setBorder(new EmptyBorder(18, 20, 14, 20));
        setContentPane(root);

        JPanel headerStack = new JPanel(new BorderLayout(0, 12));
        headerStack.setOpaque(false);
        headerStack.add(createTitlePanel(), BorderLayout.NORTH);
        headerStack.add(createControlPanel(), BorderLayout.CENTER);
        root.add(headerStack, BorderLayout.NORTH);
        root.add(createWorkspace(), BorderLayout.CENTER);
        root.add(createStatusBar(), BorderLayout.SOUTH);

        configureTable();
        indicatorSummary.setEditable(false);
        indicatorSummary.setLineWrap(true);
        indicatorSummary.setWrapStyleWord(true);
        indicatorSummary.setBackground(new Color(248, 250, 253));
        indicatorSummary.setForeground(NAVY);
        indicatorSummary.setBorder(new EmptyBorder(8, 10, 8, 10));
        indicatorSummary.setText("Indicator results will appear here.");
    }

    private JPanel createTitlePanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JPanel textPanel = new JPanel(new GridLayout(0, 1, 0, 3));
        textPanel.setOpaque(false);
        JLabel title = new JLabel("Financial Market Dashboard");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        title.setForeground(NAVY);
        JLabel subtitle = new JLabel("Concurrent live quotes and background analytics");
        subtitle.setForeground(MUTED);
        subtitle.setFont(subtitle.getFont().deriveFont(13f));
        textPanel.add(title);
        textPanel.add(subtitle);
        panel.add(textPanel, BorderLayout.WEST);
        panel.add(createLatestPriceCards(), BorderLayout.EAST);
        return panel;
    }

    private JPanel createLatestPriceCards() {
        JPanel cards = new JPanel(new GridLayout(1, SYMBOLS.size(), 8, 0));
        cards.setOpaque(false);
        for (String symbol : SYMBOLS) {
            JPanel card = new JPanel(new BorderLayout(8, 0));
            card.setBackground(SURFACE);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(224, 229, 238)),
                    new EmptyBorder(8, 12, 8, 12)));
            JLabel symbolLabel = new JLabel(symbol);
            symbolLabel.setFont(symbolLabel.getFont().deriveFont(Font.BOLD, 12f));
            symbolLabel.setForeground(MUTED);
            JLabel priceLabel = new JLabel("—");
            priceLabel.setFont(priceLabel.getFont().deriveFont(Font.BOLD, 15f));
            priceLabel.setForeground(NAVY);
            card.add(symbolLabel, BorderLayout.WEST);
            card.add(priceLabel, BorderLayout.EAST);
            latestPriceLabels.put(symbol, priceLabel);
            cards.add(card);
        }
        return cards;
    }

    private JPanel createControlPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(SURFACE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(224, 229, 238)),
                new EmptyBorder(10, 12, 10, 12)));

        stylePrimaryButton(startButton);
        styleSecondaryButton(stopButton);
        stylePrimaryButton(calculateButton);
        stopButton.setEnabled(false);

        speedSlider.setOpaque(false);
        speedSlider.setMajorTickSpacing(500);
        speedSlider.setPaintTicks(true);
        speedSlider.setPreferredSize(new Dimension(180, 38));
        updateSpeedLabel(speedSlider.getValue());

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridy = 0;
        constraints.insets = new Insets(3, 4, 3, 4);
        constraints.anchor = GridBagConstraints.WEST;
        addAt(panel, startButton, constraints, 0);
        addAt(panel, stopButton, constraints, 1);
        addAt(panel, verticalDivider(), constraints, 2);
        addAt(panel, new JLabel("Feed delay"), constraints, 3);
        addAt(panel, speedSlider, constraints, 4);
        addAt(panel, speedValueLabel, constraints, 5);
        addAt(panel, verticalDivider(), constraints, 6);
        addAt(panel, new JLabel("SMA period"), constraints, 7);
        addAt(panel, periodSpinner, constraints, 8);
        addAt(panel, new JLabel("Workers"), constraints, 9);
        addAt(panel, workerSpinner, constraints, 10);
        addAt(panel, calculateButton, constraints, 11);
        return panel;
    }

    private void addAt(
            JPanel panel,
            Component component,
            GridBagConstraints constraints,
            int gridX) {
        constraints.gridx = gridX;
        panel.add(component, constraints.clone());
    }

    private JLabel verticalDivider() {
        JLabel divider = new JLabel("  |  ");
        divider.setForeground(new Color(210, 216, 227));
        return divider;
    }

    private JSplitPane createWorkspace() {
        JPanel livePanel = surfacePanel(new BorderLayout(0, 8));
        livePanel.add(sectionHeader("Live quote stream", "Newest quotes appear at the bottom"), BorderLayout.NORTH);
        livePanel.add(new JScrollPane(quoteTable), BorderLayout.CENTER);

        JPanel analyticsPanel = surfacePanel(new BorderLayout(0, 8));
        JPanel chartHeader = sectionHeader("Indicator analytics", "Calculations use a consistent data snapshot");
        chartHeader.add(symbolSelector, BorderLayout.EAST);
        analyticsPanel.add(chartHeader, BorderLayout.NORTH);
        analyticsPanel.add(chartPanel, BorderLayout.CENTER);
        JScrollPane summaryScroll = new JScrollPane(indicatorSummary);
        summaryScroll.setBorder(BorderFactory.createLineBorder(new Color(231, 235, 242)));
        analyticsPanel.add(summaryScroll, BorderLayout.SOUTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, livePanel, analyticsPanel);
        splitPane.setResizeWeight(0.43);
        splitPane.setDividerSize(10);
        splitPane.setBorder(null);
        splitPane.setOpaque(false);
        return splitPane;
    }

    private JPanel createStatusBar() {
        JPanel panel = new JPanel(new BorderLayout(12, 0));
        panel.setOpaque(false);
        statusLabel.setForeground(MUTED);
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD, 12f));
        panel.add(statusLabel, BorderLayout.WEST);

        progressBar.setStringPainted(true);
        progressBar.setString("No calculation running");
        progressBar.setPreferredSize(new Dimension(250, 20));
        panel.add(progressBar, BorderLayout.CENTER);

        queueStatusLabel.setForeground(MUTED);
        queueStatusLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        panel.add(queueStatusLabel, BorderLayout.EAST);
        return panel;
    }

    private JPanel surfacePanel(BorderLayout layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(SURFACE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(224, 229, 238)),
                new EmptyBorder(12, 12, 12, 12)));
        return panel;
    }

    private JPanel sectionHeader(String titleText, String subtitleText) {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel labels = new JPanel(new GridLayout(0, 1, 0, 2));
        labels.setOpaque(false);
        JLabel title = new JLabel(titleText);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        title.setForeground(NAVY);
        JLabel subtitle = new JLabel(subtitleText);
        subtitle.setFont(subtitle.getFont().deriveFont(11f));
        subtitle.setForeground(MUTED);
        labels.add(title);
        labels.add(subtitle);
        header.add(labels, BorderLayout.WEST);
        return header;
    }

    private void configureTable() {
        quoteTable.setFillsViewportHeight(true);
        quoteTable.setRowHeight(25);
        quoteTable.setShowHorizontalLines(false);
        quoteTable.setGridColor(new Color(234, 237, 243));
        quoteTable.getTableHeader().setReorderingAllowed(false);
        quoteTable.getTableHeader().setFont(quoteTable.getFont().deriveFont(Font.BOLD));
        quoteTable.setSelectionBackground(new Color(224, 235, 255));
        quoteTable.setSelectionForeground(NAVY);
        quoteTable.getColumnModel().getColumn(0).setPreferredWidth(105);
        quoteTable.getColumnModel().getColumn(1).setPreferredWidth(70);
        quoteTable.getColumnModel().getColumn(2).setPreferredWidth(90);
        quoteTable.getColumnModel().getColumn(3).setPreferredWidth(85);
        quoteTable.getColumnModel().getColumn(2).setCellRenderer(new NumericRenderer(true));
        quoteTable.getColumnModel().getColumn(3).setCellRenderer(new NumericRenderer(false));
    }

    private void wireActions() {
        startButton.addActionListener(event -> startDataFeed());
        stopButton.addActionListener(event -> stopDataFeed(true));
        calculateButton.addActionListener(event -> calculateIndicators());
        speedSlider.addChangeListener(event -> {
            int delay = speedSlider.getValue();
            feedDelayMilliseconds.set(delay);
            updateSpeedLabel(delay);
        });
        symbolSelector.addActionListener(event -> showSelectedIndicator());
    }

    private void startDataFeed() {
        requireEventDispatchThread();
        if (applicationClosing.get() || !feedRunning.compareAndSet(false, true)) {
            return;
        }

        quoteQueue.clear();
        producerExecutor =
                Executors.newSingleThreadExecutor(new NamedThreadFactory("market-producer"));
        consumerExecutor =
                Executors.newSingleThreadExecutor(new NamedThreadFactory("quote-consumer"));
        producerFuture = producerExecutor.submit(new MarketSimulator(
                quoteQueue,
                feedRunning,
                feedDelayMilliseconds,
                droppedQuoteCount,
                this::reportBackgroundFailure));
        consumerFuture = consumerExecutor.submit(this::consumeQuotes);

        startButton.setEnabled(false);
        stopButton.setEnabled(true);
        setStatus("Live data feed active", GREEN);
    }

    private void stopDataFeed(boolean userInitiated) {
        requireEventDispatchThread();
        boolean wasRunning = feedRunning.getAndSet(false);
        if (producerFuture != null) {
            producerFuture.cancel(true);
        }
        if (consumerFuture != null) {
            consumerFuture.cancel(true);
        }
        shutdownExecutor(producerExecutor);
        shutdownExecutor(consumerExecutor);
        producerExecutor = null;
        consumerExecutor = null;
        quoteQueue.clear();
        cancelIndicatorCalculation();
        shutdownExecutor(indicatorExecutor);
        indicatorExecutor = null;
        startButton.setEnabled(true);
        stopButton.setEnabled(false);
        if (userInitiated && (wasRunning || calculationRunning.get())) {
            setStatus("Stopped safely — background tasks cancelled", MUTED);
        } else if (userInitiated) {
            setStatus("Data feed is already stopped", MUTED);
        }
    }

    private void consumeQuotes() {
        try {
            while (feedRunning.get() && !Thread.currentThread().isInterrupted()) {
                StockQuote quote = quoteQueue.poll(250, TimeUnit.MILLISECONDS);
                if (quote != null) {
                    historicalData.append(quote);
                    SwingUtilities.invokeLater(() -> displayQuote(quote));
                }
            }
        } catch (InterruptedException expectedDuringStop) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException unexpectedFailure) {
            feedRunning.set(false);
            reportBackgroundFailure(unexpectedFailure);
        }
    }

    private void displayQuote(StockQuote quote) {
        requireEventDispatchThread();
        if (applicationClosing.get()) {
            return;
        }
        quoteTableModel.addQuote(quote);
        JLabel priceLabel = latestPriceLabels.get(quote.getSymbol());
        if (priceLabel != null) {
            priceLabel.setText(String.format(Locale.US, "$%.2f", quote.getPrice()));
        }
        int lastRow = quoteTableModel.getRowCount() - 1;
        if (lastRow >= 0) {
            Rectangle rectangle = quoteTable.getCellRect(lastRow, 0, true);
            quoteTable.scrollRectToVisible(rectangle);
        }
    }

    private void calculateIndicators() {
        requireEventDispatchThread();
        if (applicationClosing.get() || !calculationRunning.compareAndSet(false, true)) {
            setStatus("An indicator calculation is already running", AMBER);
            return;
        }

        int period;
        int workerCount;
        try {
            periodSpinner.commitEdit();
            workerSpinner.commitEdit();
            period = ((Number) periodSpinner.getValue()).intValue();
            workerCount = ((Number) workerSpinner.getValue()).intValue();
            validateCalculationInputs(period, workerCount);
        } catch (ParseException | IllegalArgumentException invalidInput) {
            calculationRunning.set(false);
            showValidationError(invalidInput.getMessage());
            return;
        }

        Map<String, List<StockQuote>> snapshot = historicalData.snapshot();
        List<String> insufficientSymbols = new ArrayList<>();
        for (String symbol : SYMBOLS) {
            int available = snapshot.getOrDefault(symbol, Collections.emptyList()).size();
            if (available < period) {
                insufficientSymbols.add(symbol + " (" + available + "/" + period + ")");
            }
        }
        if (!insufficientSymbols.isEmpty()) {
            calculationRunning.set(false);
            showValidationError(
                    "More historical data is required. Start the feed and wait until each symbol has "
                            + period
                            + " quotes.\nMissing: "
                            + String.join(", ", insufficientSymbols));
            return;
        }

        configureIndicatorPool(workerCount);
        AtomicBoolean cancellation = new AtomicBoolean(false);
        activeCalculationCancellation.set(cancellation);
        Map<String, AtomicInteger> progressBySymbol = new LinkedHashMap<>();
        Map<String, IndicatorResult> completedResults =
                Collections.synchronizedMap(new LinkedHashMap<>());
        List<CompletableFuture<IndicatorResult>> futures = new ArrayList<>();
        activeCalculationFutures.clear();

        for (String symbol : SYMBOLS) {
            progressBySymbol.put(symbol, new AtomicInteger(0));
            List<StockQuote> symbolSnapshot = snapshot.get(symbol);
            CompletableFuture<IndicatorResult> future = CompletableFuture.supplyAsync(
                    () -> IndicatorCalculator.calculateSimpleMovingAverage(
                            symbol,
                            symbolSnapshot,
                            period,
                            cancellation::get,
                            progress -> {
                                progressBySymbol.get(symbol).set(progress);
                                postOverallProgress(progressBySymbol);
                            },
                            true),
                    indicatorExecutor).thenApply(result -> {
                        completedResults.put(symbol, result);
                        return result;
                    });
            futures.add(future);
        }
        activeCalculationFutures.addAll(futures);

        calculateButton.setEnabled(false);
        progressBar.setValue(0);
        progressBar.setString("Calculating on " + workerCount + " worker(s)...");
        setStatus("Calculating indicators on a consistent snapshot", AMBER);

        CompletableFuture.allOf(futures.toArray(new CompletableFuture<?>[0]))
                .whenComplete((ignored, failure) -> SwingUtilities.invokeLater(
                        () -> finishIndicatorCalculation(completedResults, failure)));
    }

    private void validateCalculationInputs(int period, int workerCount) {
        if (period < 2 || period > 200) {
            throw new IllegalArgumentException("SMA period must be a whole number from 2 to 200.");
        }
        if (workerCount < 1 || workerCount > 4) {
            throw new IllegalArgumentException("Worker count must be a whole number from 1 to 4.");
        }
    }

    private void configureIndicatorPool(int workerCount) {
        if (indicatorExecutor == null || indicatorExecutor.isShutdown()) {
            indicatorExecutor = new ThreadPoolExecutor(
                    workerCount,
                    4,
                    10L,
                    TimeUnit.SECONDS,
                    new LinkedBlockingQueue<>(),
                    new NamedThreadFactory("indicator-worker"));
            indicatorExecutor.allowCoreThreadTimeOut(true);
        } else {
            indicatorExecutor.setCorePoolSize(workerCount);
        }
    }

    private void postOverallProgress(Map<String, AtomicInteger> progressBySymbol) {
        int total = 0;
        for (AtomicInteger value : progressBySymbol.values()) {
            total += value.get();
        }
        int overall = total / progressBySymbol.size();
        SwingUtilities.invokeLater(() -> {
            if (!applicationClosing.get() && calculationRunning.get()) {
                progressBar.setValue(overall);
                progressBar.setString("Indicator progress: " + overall + "%");
            }
        });
    }

    private void finishIndicatorCalculation(
            Map<String, IndicatorResult> completedResults,
            Throwable failure) {
        requireEventDispatchThread();
        activeCalculationFutures.clear();
        calculationRunning.set(false);
        calculateButton.setEnabled(true);

        Throwable rootFailure = unwrapFailure(failure);
        if (rootFailure != null) {
            progressBar.setValue(0);
            progressBar.setString("Calculation stopped");
            if (rootFailure instanceof CancellationException) {
                setStatus("Indicator calculation cancelled safely", MUTED);
            } else {
                setStatus("Indicator calculation failed: " + safeMessage(rootFailure), RED);
                if (!applicationClosing.get()) {
                    JOptionPane.showMessageDialog(
                            this,
                            "The indicator calculation could not be completed.\n"
                                    + safeMessage(rootFailure),
                            "Calculation error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
            return;
        }

        latestIndicatorResults.clear();
        latestIndicatorResults.putAll(completedResults);
        showSelectedIndicator();
        updateIndicatorSummary();
        progressBar.setValue(100);
        progressBar.setString("Indicators complete");
        setStatus(
                "Indicators completed at " + COMPLETION_TIME.format(java.time.Instant.now()),
                GREEN);
    }

    private void showSelectedIndicator() {
        requireEventDispatchThread();
        String selectedSymbol = (String) symbolSelector.getSelectedItem();
        chartPanel.setResult(latestIndicatorResults.get(selectedSymbol));
    }

    private void updateIndicatorSummary() {
        StringBuilder summary = new StringBuilder();
        for (String symbol : SYMBOLS) {
            IndicatorResult result = latestIndicatorResults.get(symbol);
            if (result != null) {
                summary.append(String.format(
                        Locale.US,
                        "%s  Latest SMA: $%.2f   Range: $%.2f–$%.2f   Samples: %d%n",
                        symbol,
                        result.getLatestMovingAverage(),
                        result.getMinimumPrice(),
                        result.getMaximumPrice(),
                        result.getPrices().size()));
            }
        }
        indicatorSummary.setText(summary.toString().trim());
        indicatorSummary.setCaretPosition(0);
    }

    private void cancelIndicatorCalculation() {
        AtomicBoolean cancellation = activeCalculationCancellation.get();
        cancellation.set(true);
        synchronized (activeCalculationFutures) {
            for (CompletableFuture<IndicatorResult> future : activeCalculationFutures) {
                future.cancel(true);
            }
        }
    }

    private void refreshMetrics() {
        requireEventDispatchThread();
        queueStatusLabel.setText(
                "Queue "
                        + quoteQueue.size()
                        + "/250  •  Dropped "
                        + droppedQuoteCount.sum());
    }

    private void updateSpeedLabel(int delay) {
        speedValueLabel.setText(delay + " ms");
        speedValueLabel.setForeground(MUTED);
    }

    private void reportBackgroundFailure(Throwable failure) {
        SwingUtilities.invokeLater(() -> {
            if (applicationClosing.get()) {
                return;
            }
            startButton.setEnabled(true);
            stopButton.setEnabled(false);
            setStatus("Background task failed: " + safeMessage(failure), RED);
            JOptionPane.showMessageDialog(
                    this,
                    "A background task stopped unexpectedly.\n" + safeMessage(failure),
                    "Background task error",
                    JOptionPane.ERROR_MESSAGE);
        });
    }

    private void showValidationError(String message) {
        setStatus("Input validation failed", RED);
        JOptionPane.showMessageDialog(
                this,
                message == null ? "Please enter valid calculation settings." : message,
                "Check calculation settings",
                JOptionPane.WARNING_MESSAGE);
    }

    private void shutdownApplication() {
        requireEventDispatchThread();
        if (!applicationClosing.compareAndSet(false, true)) {
            return;
        }
        metricsTimer.stop();
        feedRunning.set(false);
        cancelIndicatorCalculation();
        if (producerFuture != null) {
            producerFuture.cancel(true);
        }
        if (consumerFuture != null) {
            consumerFuture.cancel(true);
        }
        shutdownExecutor(producerExecutor);
        shutdownExecutor(consumerExecutor);
        shutdownExecutor(indicatorExecutor);
        dispose();
    }

    private static void shutdownExecutor(ExecutorService executor) {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private void setStatus(String text, Color color) {
        requireEventDispatchThread();
        statusLabel.setText(text);
        statusLabel.setForeground(color);
    }

    private static Throwable unwrapFailure(Throwable failure) {
        if (failure == null) {
            return null;
        }
        Throwable current = failure;
        while ((current instanceof CompletionException) && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String safeMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank()
                ? failure.getClass().getSimpleName()
                : message;
    }

    private static void stylePrimaryButton(JButton button) {
        // Aqua may ignore a custom background while keeping white foreground,
        // which makes the button text invisible. BasicButtonUI gives the
        // coursework dashboard consistent button rendering on every platform.
        button.setUI(new BasicButtonUI());
        button.setBackground(BLUE);
        button.setForeground(Color.WHITE);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setBorderPainted(false);
        button.setBorder(new EmptyBorder(9, 14, 9, 14));
    }

    private static void styleSecondaryButton(JButton button) {
        button.setUI(new BasicButtonUI());
        button.setBackground(new Color(236, 239, 245));
        button.setForeground(NAVY);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setBorderPainted(false);
        button.setBorder(new EmptyBorder(9, 14, 9, 14));
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("This operation must run on Swing's EDT.");
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {
        private final String prefix;
        private final AtomicInteger sequence = new AtomicInteger(1);

        private NamedThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, prefix + "-" + sequence.getAndIncrement());
            thread.setUncaughtExceptionHandler((failedThread, failure) ->
                    failure.printStackTrace(System.err));
            return thread;
        }
    }

    private static final class NumericRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        private final boolean currency;

        private NumericRenderer(boolean currency) {
            this.currency = currency;
            setHorizontalAlignment(SwingConstants.RIGHT);
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table,
                Object value,
                boolean selected,
                boolean hasFocus,
                int row,
                int column) {
            super.getTableCellRendererComponent(table, value, selected, hasFocus, row, column);
            double number = value instanceof Number ? ((Number) value).doubleValue() : 0.0;
            setText(currency
                    ? String.format(Locale.US, "$%.2f", number)
                    : String.format(Locale.US, "%+.3f", number));
            if (!selected && !currency) {
                setForeground(number > 0.0 ? GREEN : number < 0.0 ? RED : MUTED);
            }
            return this;
        }
    }
}
