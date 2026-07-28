package com.coventry.marketdashboard;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;

public final class QuoteTableModel extends AbstractTableModel {
    private static final long serialVersionUID = 1L;
    private static final String[] COLUMN_NAMES = { "Time", "Symbol", "Price", "Change" };
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    private final transient List<QuoteRow> rows = new ArrayList<>();
    private final transient Map<String, Double> latestPrices = new HashMap<>();
    private final int maximumRows;

    public QuoteTableModel(int maximumRows) {
        if (maximumRows < 1) {
            throw new IllegalArgumentException("maximumRows must be positive");
        }
        this.maximumRows = maximumRows;
    }

    public void addQuote(StockQuote quote) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("QuoteTableModel must be updated on the Swing EDT.");
        }

        Double previousPrice = latestPrices.put(quote.getSymbol(), quote.getPrice());
        double change = previousPrice == null ? 0.0 : quote.getPrice() - previousPrice;

        if (rows.size() == maximumRows) {
            rows.remove(0);
            fireTableRowsDeleted(0, 0);
        }
        rows.add(new QuoteRow(quote, change));
        int insertedRow = rows.size() - 1;
        fireTableRowsInserted(insertedRow, insertedRow);
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMN_NAMES.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMN_NAMES[column];
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return switch (columnIndex) {
            case 2, 3 -> Double.class;
            default -> String.class;
        };
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        QuoteRow row = rows.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> TIME_FORMAT.format(row.quote.getTimestamp());
            case 1 -> row.quote.getSymbol();
            case 2 -> row.quote.getPrice();
            case 3 -> row.change;
            default -> throw new IndexOutOfBoundsException("Unknown column: " + columnIndex);
        };
    }

    private static final class QuoteRow {
        private final StockQuote quote;
        private final double change;

        private QuoteRow(StockQuote quote, double change) {
            this.quote = quote;
            this.change = change;
        }
    }
}
