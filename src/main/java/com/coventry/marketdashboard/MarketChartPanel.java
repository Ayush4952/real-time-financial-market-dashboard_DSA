package com.coventry.marketdashboard;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.Locale;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public final class MarketChartPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final Color NAVY = new Color(20, 32, 54);
    private static final Color GRID = new Color(223, 228, 237);
    private static final Color PRICE_COLOR = new Color(38, 108, 244);
    private static final Color AVERAGE_COLOR = new Color(244, 151, 44);
    private static final Color MUTED_TEXT = new Color(100, 112, 132);

    private transient IndicatorResult result;

    public MarketChartPanel() {
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(620, 390));
    }

    public void setResult(IndicatorResult result) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Chart data must be changed on the Swing EDT.");
        }
        this.result = result;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g2 = (Graphics2D) graphics.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (result == null || result.getPrices().isEmpty()) {
                paintEmptyState(g2);
                return;
            }
            paintChart(g2, result);
        } finally {
            g2.dispose();
        }
    }

    private void paintEmptyState(Graphics2D g2) {
        g2.setColor(NAVY);
        g2.setFont(getFont().deriveFont(Font.BOLD, 18f));
        drawCentered(g2, "Indicator chart", getHeight() / 2 - 12);
        g2.setColor(MUTED_TEXT);
        g2.setFont(getFont().deriveFont(Font.PLAIN, 13f));
        drawCentered(g2, "Collect quotes, then select Calculate Indicators", getHeight() / 2 + 18);
    }

    private void paintChart(Graphics2D g2, IndicatorResult chartResult) {
        int left = 68;
        int right = Math.max(left + 20, getWidth() - 24);
        int top = 58;
        int bottom = Math.max(top + 20, getHeight() - 52);
        int plotWidth = right - left;
        int plotHeight = bottom - top;

        double minimum = chartResult.getMinimumPrice();
        double maximum = chartResult.getMaximumPrice();
        double padding = Math.max(0.5, (maximum - minimum) * 0.12);
        double low = minimum - padding;
        double high = maximum + padding;

        g2.setColor(NAVY);
        g2.setFont(getFont().deriveFont(Font.BOLD, 17f));
        g2.drawString(
                chartResult.getSymbol() + " — Price and " + chartResult.getPeriod() + "-quote SMA",
                left,
                28);

        g2.setFont(getFont().deriveFont(Font.PLAIN, 12f));
        g2.setStroke(new BasicStroke(1f));
        for (int line = 0; line <= 4; line++) {
            int y = top + line * plotHeight / 4;
            double value = high - line * (high - low) / 4.0;
            g2.setColor(GRID);
            g2.drawLine(left, y, right, y);
            g2.setColor(MUTED_TEXT);
            String label = String.format(Locale.US, "$%.2f", value);
            FontMetrics metrics = g2.getFontMetrics();
            g2.drawString(label, left - metrics.stringWidth(label) - 8, y + 4);
        }

        List<Double> prices = chartResult.getPrices();
        List<Double> averages = chartResult.getMovingAverages();
        drawSeries(g2, prices, low, high, left, top, plotWidth, plotHeight, PRICE_COLOR, false);
        drawSeries(g2, averages, low, high, left, top, plotWidth, plotHeight, AVERAGE_COLOR, true);

        int legendY = getHeight() - 22;
        paintLegendItem(g2, left, legendY, PRICE_COLOR, "Price");
        paintLegendItem(g2, left + 82, legendY, AVERAGE_COLOR, "Simple moving average");

        g2.setColor(MUTED_TEXT);
        String summary = String.format(
                Locale.US,
                "%d quotes  •  Latest SMA $%.2f",
                prices.size(),
                chartResult.getLatestMovingAverage());
        FontMetrics metrics = g2.getFontMetrics();
        g2.drawString(summary, right - metrics.stringWidth(summary), legendY + 4);
    }

    private void drawSeries(
            Graphics2D g2,
            List<Double> values,
            double low,
            double high,
            int left,
            int top,
            int plotWidth,
            int plotHeight,
            Color color,
            boolean skipNaN) {
        Path2D path = new Path2D.Double();
        boolean started = false;
        int denominator = Math.max(1, values.size() - 1);
        for (int index = 0; index < values.size(); index++) {
            double value = values.get(index);
            if (!Double.isFinite(value)) {
                if (!skipNaN) {
                    started = false;
                }
                continue;
            }
            double normalized = (value - low) / (high - low);
            double x = left + (double) index * plotWidth / denominator;
            double y = top + plotHeight - normalized * plotHeight;
            if (!started) {
                path.moveTo(x, y);
                started = true;
            } else {
                path.lineTo(x, y);
            }
        }
        g2.setColor(color);
        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(path);
    }

    private void paintLegendItem(Graphics2D g2, int x, int y, Color color, String label) {
        g2.setColor(color);
        g2.setStroke(new BasicStroke(3f));
        g2.drawLine(x, y, x + 20, y);
        g2.setColor(MUTED_TEXT);
        g2.drawString(label, x + 27, y + 4);
    }

    private void drawCentered(Graphics2D g2, String text, int y) {
        FontMetrics metrics = g2.getFontMetrics();
        g2.drawString(text, (getWidth() - metrics.stringWidth(text)) / 2, y);
    }
}
