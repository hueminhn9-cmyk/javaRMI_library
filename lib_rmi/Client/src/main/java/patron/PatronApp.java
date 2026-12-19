package patron;

import common.rmi.Config;

import javax.swing.*;

public class PatronApp {
    public static void main(String[] args) {
        Config.applyArgs(args);
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            e.printStackTrace();
        }
        SwingUtilities.invokeLater(() -> {
            new LoginGUI().setVisible(true);
        });
    }
}
