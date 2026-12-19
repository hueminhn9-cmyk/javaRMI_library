package admin.pages;

import admin.ManagerController;
import common.model.*;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.rmi.RemoteException;
import java.sql.Timestamp;
import java.util.List;

public class NotifyManagePanel extends JPanel {
    private ManagerController controller;
    private TableRowSorter<DefaultTableModel> sorter;

    private JTextField tf_ID_Notification;
    private JComboBox<Patron> cb_patron_Notification;
    private JTextArea ta_message;

    private JButton btn_create_Notification;
    private JButton btn_update_Notification;
    private JButton btn_delete_Notification;
    private JButton btn_send_all;
    private JButton btn_refresh_Notification;

    private JTable tbl_Notification;
    private JScrollPane sp_Notification;
    private JTextField tf_search_Notification;

    public NotifyManagePanel(ManagerController controller) {
        this.controller = controller;
        initComponents();
        showTableNotification();
        showDataComboBoxPatrons();
    }

    private void initComponents() {
        setLayout(new BorderLayout(15, 15));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        // Left Form Card
        JPanel formCard = new JPanel(new GridBagLayout());
        formCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1), " Quản Lý & Gửi Thông Báo ",
                javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.TOP,
                new Font("Segoe UI", Font.BOLD, 14), new Color(30, 41, 59)
        ));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 10, 8, 10);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        tf_ID_Notification = new JTextField();
        tf_ID_Notification.setEditable(false);
        styleTextField(tf_ID_Notification);

        cb_patron_Notification = new JComboBox<>();
        cb_patron_Notification.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cb_patron_Notification.setPreferredSize(new Dimension(220, 36));

        ta_message = new JTextArea(5, 20);
        ta_message.setLineWrap(true);
        ta_message.setWrapStyleWord(true);
        ta_message.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        JScrollPane msgScroll = new JScrollPane(ta_message);

        gbc.gridx = 0; gbc.gridy = 0; formCard.add(createLabel("Mã TB (ID):"), gbc);
        gbc.gridx = 1; formCard.add(tf_ID_Notification, gbc);

        gbc.gridx = 0; gbc.gridy = 1; formCard.add(createLabel("Người Nhận:"), gbc);
        gbc.gridx = 1; formCard.add(cb_patron_Notification, gbc);

        gbc.gridx = 0; gbc.gridy = 2; formCard.add(createLabel("Nội Dung:"), gbc);
        gbc.gridx = 1; formCard.add(msgScroll, gbc);

        JPanel btnPanel = new JPanel(new GridLayout(3, 2, 8, 8));
        btnPanel.setBorder(BorderFactory.createEmptyBorder(12, 0, 12, 0));

        btn_create_Notification = createBtn("Gửi 1 Người", "/images/paper-plane.png", new Color(22, 163, 74));
        btn_create_Notification.addActionListener(e -> btn_create_NotificationActionPerformed());

        btn_update_Notification = createBtn("Cập Nhật", "/images/edit.png", new Color(37, 99, 235));
        btn_update_Notification.addActionListener(e -> btn_update_NotificationActionPerformed());

        btn_delete_Notification = createBtn("Xóa TB", "/images/bin.png", new Color(220, 38, 38));
        btn_delete_Notification.addActionListener(e -> btn_delete_NotificationActionPerformed());

        btn_send_all = createBtn("Gửi Tất Cả", "/images/notification.png", new Color(139, 92, 246));
        btn_send_all.addActionListener(e -> btn_send_allActionPerformed());

        btn_refresh_Notification = createBtn("Làm Mới", "/images/refresh.png", new Color(75, 85, 99));
        btn_refresh_Notification.addActionListener(e -> btn_refresh_NotificationActionPerformed());

        btnPanel.add(btn_create_Notification);
        btnPanel.add(btn_update_Notification);
        btnPanel.add(btn_delete_Notification);
        btnPanel.add(btn_send_all);
        btnPanel.add(btn_refresh_Notification);

        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 2;
        formCard.add(btnPanel, gbc);

        JScrollPane formScroll = new JScrollPane(formCard);
        formScroll.setBorder(null);
        formScroll.setPreferredSize(new Dimension(420, 520));
        add(formScroll, BorderLayout.WEST);

        // Right Table Panel
        JPanel tablePanel = new JPanel(new BorderLayout(10, 10));
        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 8));

        JLabel searchIcon = new JLabel();
        java.net.URL searchImgUrl = getClass().getResource("/images/search_32.png");
        if (searchImgUrl != null) {
            searchIcon.setIcon(new ImageIcon(searchImgUrl));
        } else {
            searchIcon.setText("🔍");
            searchIcon.setFont(new Font("Segoe UI", Font.BOLD, 16));
        }

        JLabel searchLabel = new JLabel("Tìm Kiếm Thông Báo: ");
        searchLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
        searchLabel.setForeground(new Color(30, 41, 59));

        tf_search_Notification = new JTextField(25);
        styleTextField(tf_search_Notification);
        tf_search_Notification.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applySearch(tf_search_Notification.getText()); }
            @Override public void removeUpdate(DocumentEvent e) { applySearch(tf_search_Notification.getText()); }
            @Override public void changedUpdate(DocumentEvent e) { applySearch(tf_search_Notification.getText()); }
            private void applySearch(String str) {
                if (sorter != null) {
                    if (str == null || str.isEmpty()) sorter.setRowFilter(null);
                    else sorter.setRowFilter(RowFilter.regexFilter("(?i)" + str));
                }
            }
        });

        topBar.add(searchIcon);
        topBar.add(searchLabel);
        topBar.add(tf_search_Notification);

        tablePanel.add(topBar, BorderLayout.NORTH);

        tbl_Notification = new JTable();
        tbl_Notification.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent evt) {
                tbl_NotificationMousePressed();
            }
        });
        sp_Notification = new JScrollPane(tbl_Notification);
        tablePanel.add(sp_Notification, BorderLayout.CENTER);

        add(tablePanel, BorderLayout.CENTER);
    }

    public synchronized void showTableNotification() {
        try {
            Response response = controller.getNotificationsController();
            if (response != null && response.getData() instanceof DefaultTableModel) {
                DefaultTableModel model = (DefaultTableModel) response.getData();
                sorter = new TableRowSorter<>(model);
                tbl_Notification.setModel(model);
                tbl_Notification.setRowSorter(sorter);
                String currentSearch = tf_search_Notification.getText();
                if (currentSearch != null && !currentSearch.isEmpty()) {
                    sorter.setRowFilter(RowFilter.regexFilter("(?i)" + currentSearch));
                }
                tbl_Notification.getTableHeader().setDefaultRenderer(new CustomHeaderRenderer());
                tbl_Notification.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                tbl_Notification.setRowHeight(34);
                tbl_Notification.setDefaultEditor(Object.class, null);
                TableColumn indexColumn = tbl_Notification.getColumnModel().getColumn(0);
                indexColumn.setCellRenderer(new CenteredTableCellRenderer());
                indexColumn.setMaxWidth(80);
                sp_Notification.setViewportView(tbl_Notification);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    public synchronized void showDataComboBoxPatrons() {
        try {
            Response response = controller.getDataComboBoxPatrons();
            cb_patron_Notification.removeAllItems();
            if (response != null && response.getData() instanceof List) {
                List<Patron> list = (List<Patron>) response.getData();
                for (Patron p : list) cb_patron_Notification.addItem(p);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    private void tbl_NotificationMousePressed() {
        int selectedRow = tbl_Notification.getSelectedRow();
        if (selectedRow != -1) {
            int modelRow = tbl_Notification.convertRowIndexToModel(selectedRow);
            DefaultTableModel model = (DefaultTableModel) tbl_Notification.getModel();

            int notifId = Integer.parseInt(String.valueOf(model.getValueAt(modelRow, 0)));
            if (!controller.acquireLock(this, "notification", notifId)) {
                tf_ID_Notification.setText("");
                ta_message.setText("");
                btn_update_Notification.setEnabled(false);
                btn_delete_Notification.setEnabled(false);
                return;
            }
            btn_update_Notification.setEnabled(true);
            btn_delete_Notification.setEnabled(true);

            tf_ID_Notification.setText(String.valueOf(notifId));
            ta_message.setText(String.valueOf(model.getValueAt(modelRow, 2)));
            String email = String.valueOf(model.getValueAt(modelRow, 3));
            for (int i = 0; i < cb_patron_Notification.getItemCount(); i++) {
                if (cb_patron_Notification.getItemAt(i).toString().equalsIgnoreCase(email)) {
                    cb_patron_Notification.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void btn_create_NotificationActionPerformed() {
        Patron patron = (Patron) cb_patron_Notification.getSelectedItem();
        String msg = ta_message.getText().trim();
        if (patron == null || msg.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn độc giả và nhập nội dung thông báo!");
            return;
        }
        try {
            Notification notif = new Notification();
            notif.setPatron_id(patron.getId());
            notif.setMessage(msg);
            notif.setSend_at(new Timestamp(System.currentTimeMillis()));

            Response response = controller.createNotificationController(notif);
            if (response != null) {
                JOptionPane.showMessageDialog(this, response.getData());
                btn_refresh_NotificationActionPerformed();
            }
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_update_NotificationActionPerformed() {
        String idText = tf_ID_Notification.getText().trim();
        Patron patron = (Patron) cb_patron_Notification.getSelectedItem();
        String msg = ta_message.getText().trim();
        if (idText.isEmpty() || patron == null || msg.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn thông báo và nhập đầy đủ thông tin!");
            return;
        }
        try {
            Notification notif = new Notification();
            notif.setId(Integer.parseInt(idText));
            notif.setPatron_id(patron.getId());
            notif.setMessage(msg);
            notif.setSend_at(new Timestamp(System.currentTimeMillis()));

            Response response = controller.updateNotificationController(notif);
            if (response != null) {
                JOptionPane.showMessageDialog(this, response.getData());
                btn_refresh_NotificationActionPerformed();
            }
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_delete_NotificationActionPerformed() {
        String idText = tf_ID_Notification.getText().trim();
        if (idText.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn thông báo cần xóa!");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this, "Bạn có chắc chắn muốn xóa thông báo ID " + idText + "?", "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            try {
                Response response = controller.deleteNotificationController(Integer.parseInt(idText));
                if (response != null) {
                    JOptionPane.showMessageDialog(this, response.getData());
                    btn_refresh_NotificationActionPerformed();
                }
            } catch (RemoteException ex) {
                ex.printStackTrace();
            }
        }
    }

    private void btn_send_allActionPerformed() {
        String msg = ta_message.getText().trim();
        if (msg.isEmpty()) {
            msg = JOptionPane.showInputDialog(this, "Nhập nội dung thông báo gửi tới TẤT CẢ độc giả:");
            if (msg == null || msg.trim().isEmpty()) return;
            msg = msg.trim();
        }
        try {
            Response res = controller.getDataComboBoxPatrons();
            if (res != null && res.getData() instanceof List) {
                List<Patron> patrons = (List<Patron>) res.getData();
                Timestamp now = new Timestamp(System.currentTimeMillis());
                for (Patron p : patrons) {
                    Notification notif = new Notification();
                    notif.setPatron_id(p.getId());
                    notif.setMessage(msg);
                    notif.setSend_at(now);
                    controller.createNotificationController(notif);
                }
                JOptionPane.showMessageDialog(this, "Đã gửi thông báo tới " + patrons.size() + " độc giả!");
                btn_refresh_NotificationActionPerformed();
            }
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_refresh_NotificationActionPerformed() {
        controller.releaseCurrentLock();
        tf_ID_Notification.setText("");
        ta_message.setText("");
        btn_update_Notification.setEnabled(true);
        btn_delete_Notification.setEnabled(true);
        showTableNotification();
        showDataComboBoxPatrons();
    }

    private JLabel createLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        return lbl;
    }

    private JButton createBtn(String text, String iconPath, Color bg) {
        JButton btn = new JButton(text);
        btn.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        if (iconPath != null) {
            try {
                btn.setIcon(new ImageIcon(getClass().getResource(iconPath)));
            } catch (Exception ignored) {}
        }
        btn.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btn.setBackground(Color.WHITE);
        btn.setForeground(Color.BLACK);
        btn.setBorder(BorderFactory.createCompoundBorder(
                new javax.swing.border.LineBorder(bg, 2, true),
                new javax.swing.border.EmptyBorder(5, 10, 5, 10)
        ));
        btn.setFocusPainted(false);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btn.setPreferredSize(new Dimension(135, 40));
        return btn;
    }

    private void styleTextField(JTextField tf) {
        tf.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        tf.setPreferredSize(new Dimension(220, 38));
        tf.setMargin(new Insets(4, 8, 4, 8));
    }
}
