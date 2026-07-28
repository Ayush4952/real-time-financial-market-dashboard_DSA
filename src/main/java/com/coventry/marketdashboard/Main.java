package com.coventry.marketdashboard;

import java.awt.EventQueue;
import javax.swing.UIManager;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        installSystemLookAndFeel();
        EventQueue.invokeLater(() -> {
            MarketDashboardFrame dashboard = new MarketDashboardFrame();
            dashboard.setVisible(true);
        });
    }

    private static void installSystemLookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException ignored) {

        }
    }
}
