package admin.pages;

import admin.ManagerController;
import common.model.*;
import common.rmi.Config;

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
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

public class CheckoutManagePanel extends JPanel {
    private ManagerController controller;
    private TableRowSorter<DefaultTableModel> sorter;

    private JTextField tf_ID_Checkout;
    private JComboBox<Patron> cb_patron_Checkout;
    private JComboBox<BookCopy> cb_book_Checkout;
    private JTextField tf_start_Checkout;
    private JTextField tf_end_Checkout;
    private JCheckBox checkBox_Checkout;

    private JButton btn_create_Checkout;
    private JButton btn_update_Checkout;
    private JButton btn_delete_Checkout;
    private JButton btn_refresh_Checkout;

    private JTable tbl_Checkout;
    private JScrollPane sp_Checkout;
    private JTextField tf_search_Checkout;

    public CheckoutManagePanel(ManagerController controller) {
        this.controller = controller;
        initComponents();
        showTableCheckout();
        showDataComboBoxPatrons();
        showDataComboBoxBookCopies();
        resetTimeFields();
    }

    private void initComponents() {
        setLayout(new BorderLayout(15, 15));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        // Left Form Card
        JPanel formCard = new JPanel(new GridBagLayout());
        formCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1), " Thông Tin Phiếu Mượn / Trả ",
                javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.TOP,
                new Font("Segoe UI", Font.BOLD, 14), new Color(30, 41, 59)
        ));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 10, 8, 10);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        tf_ID_Checkout = new JTextField();
        tf_ID_Checkout.setEditable(false);
        styleTextField(tf_ID_Checkout);

        cb_patron_Checkout = new JComboBox<>();
        cb_patron_Checkout.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cb_patron_Checkout.setPreferredSize(new Dimension(220, 36));

        cb_book_Checkout = new JComboBox<>();
        cb_book_Checkout.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cb_book_Checkout.setPreferredSize(new Dimension(220, 36));

        tf_start_Checkout = new JTextField();
        styleTextField(tf_start_Checkout);

        tf_end_Checkout = new JTextField();
        styleTextField(tf_end_Checkout);

        checkBox_Checkout = new JCheckBox("Đã duyệt / Đã trả (Approved)");
        checkBox_Checkout.setFont(new Font("Segoe UI", Font.BOLD, 13));
        checkBox_Checkout.setForeground(new Color(30, 41, 59));

        gbc.gridx = 0; gbc.gridy = 0; formCard.add(createLabel("Mã Phiếu (ID):"), gbc);
        gbc.gridx = 1; formCard.add(tf_ID_Checkout, gbc);

        gbc.gridx = 0; gbc.gridy = 1; formCard.add(createLabel("Độc Giả (Email):"), gbc);
        gbc.gridx = 1; formCard.add(cb_patron_Checkout, gbc);

        gbc.gridx = 0; gbc.gridy = 2; formCard.add(createLabel("Bản Sao Sách:"), gbc);
        gbc.gridx = 1; formCard.add(cb_book_Checkout, gbc);

        gbc.gridx = 0; gbc.gridy = 3; formCard.add(createLabel("Thời Gian Mượn:"), gbc);
        gbc.gridx = 1; formCard.add(tf_start_Checkout, gbc);

        gbc.gridx = 0; gbc.gridy = 4; formCard.add(createLabel("Hạn Trả:"), gbc);
        gbc.gridx = 1; formCard.add(tf_end_Checkout, gbc);

        gbc.gridx = 0; gbc.gridy = 5; formCard.add(createLabel("Trạng Thái:"), gbc);
        gbc.gridx = 1; formCard.add(checkBox_Checkout, gbc);

        JPanel btnPanel = new JPanel(new GridLayout(2, 2, 8, 8));
        btnPanel.setBorder(BorderFactory.createEmptyBorder(12, 0, 12, 0));

        btn_create_Checkout = createBtn("Thêm Mới", "/images/add.png", new Color(22, 163, 74));
        btn_create_Checkout.addActionListener(e -> btn_create_CheckoutActionPerformed());

        btn_update_Checkout = createBtn("Cập Nhật", "/images/edit.png", new Color(37, 99, 235));
        btn_update_Checkout.addActionListener(e -> btn_update_CheckoutActionPerformed());

        btn_delete_Checkout = createBtn("Xóa / Trả", "/images/bin.png", new Color(220, 38, 38));
        btn_delete_Checkout.addActionListener(e -> btn_delete_CheckoutActionPerformed());

        btn_refresh_Checkout = createBtn("Làm Mới", "/images/refresh.png", new Color(75, 85, 99));
        btn_refresh_Checkout.addActionListener(e -> btn_refresh_CheckoutActionPerformed());

        btnPanel.add(btn_create_Checkout);
        btnPanel.add(btn_update_Checkout);
        btnPanel.add(btn_delete_Checkout);
        btnPanel.add(btn_refresh_Checkout);

        gbc.gridx = 0; gbc.gridy = 6; gbc.gridwidth = 2;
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

        JLabel searchLabel = new JLabel("Tìm Kiếm Mượn Trả: ");
        searchLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
        searchLabel.setForeground(new Color(30, 41, 59));

        tf_search_Checkout = new JTextField(25);
        styleTextField(tf_search_Checkout);
        tf_search_Checkout.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applySearch(tf_search_Checkout.getText()); }
            @Override public void removeUpdate(DocumentEvent e) { applySearch(tf_search_Checkout.getText()); }
            @Override public void changedUpdate(DocumentEvent e) { applySearch(tf_search_Checkout.getText()); }
            private void applySearch(String str) {
                if (sorter != null) {
                    if (str == null || str.isEmpty()) sorter.setRowFilter(null);
                    else sorter.setRowFilter(RowFilter.regexFilter("(?i)" + str));
                }
            }
        });

        topBar.add(searchIcon);
        topBar.add(searchLabel);
        topBar.add(tf_search_Checkout);

        tablePanel.add(topBar, BorderLayout.NORTH);

        tbl_Checkout = new JTable();
        tbl_Checkout.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent evt) {
                tbl_CheckoutMousePressed();
            }
        });
        sp_Checkout = new JScrollPane(tbl_Checkout);
        tablePanel.add(sp_Checkout, BorderLayout.CENTER);

        add(tablePanel, BorderLayout.CENTER);
    }

    public synchronized void showTableCheckout() {
        try {
            Response response = controller.getCheckoutsController();
            if (response != null && response.getData() instanceof DefaultTableModel) {
                DefaultTableModel model = (DefaultTableModel) response.getData();
                sorter = new TableRowSorter<>(model);
                tbl_Checkout.setModel(model);
                tbl_Checkout.setRowSorter(sorter);
                String currentSearch = tf_search_Checkout.getText();
                if (currentSearch != null && !currentSearch.isEmpty()) {
                    sorter.setRowFilter(RowFilter.regexFilter("(?i)" + currentSearch));
                }
                tbl_Checkout.getTableHeader().setDefaultRenderer(new CustomHeaderRenderer());
                tbl_Checkout.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                tbl_Checkout.setRowHeight(34);
                tbl_Checkout.setDefaultEditor(Object.class, null);
                TableColumn indexColumn = tbl_Checkout.getColumnModel().getColumn(0);
                indexColumn.setCellRenderer(new CenteredTableCellRenderer());
                indexColumn.setMaxWidth(80);
                sp_Checkout.setViewportView(tbl_Checkout);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    public synchronized void showDataComboBoxPatrons() {
        try {
            Response response = controller.getDataComboBoxPatrons();
            cb_patron_Checkout.removeAllItems();
            if (response != null && response.getData() instanceof List) {
                List<Patron> list = (List<Patron>) response.getData();
                for (Patron p : list) cb_patron_Checkout.addItem(p);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    public synchronized void showDataComboBoxBookCopies() {
        try {
            Response response = controller.getDataComboBoxBookCopies();
            cb_book_Checkout.removeAllItems();
            if (response != null && response.getData() instanceof List) {
                List<BookCopy> list = (List<BookCopy>) response.getData();
                for (BookCopy bc : list) cb_book_Checkout.addItem(bc);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    private void tbl_CheckoutMousePressed() {
        int selectedRow = tbl_Checkout.getSelectedRow();
        if (selectedRow != -1) {
            int modelRow = tbl_Checkout.convertRowIndexToModel(selectedRow);
            DefaultTableModel model = (DefaultTableModel) tbl_Checkout.getModel();

            int checkoutId = Integer.parseInt(String.valueOf(model.getValueAt(modelRow, 0)));
            if (!controller.acquireLock(this, "checkout", checkoutId)) {
                clearFormFields();
                btn_update_Checkout.setEnabled(false);
                btn_delete_Checkout.setEnabled(false);
                return;
            }
            btn_update_Checkout.setEnabled(true);
            btn_delete_Checkout.setEnabled(true);

            String patronEmail = String.valueOf(model.getValueAt(modelRow, 1));
            String bookTitle = String.valueOf(model.getValueAt(modelRow, 3));
            String startTime = String.valueOf(model.getValueAt(modelRow, 4));
            String endTime = String.valueOf(model.getValueAt(modelRow, 5));
            String approved = String.valueOf(model.getValueAt(modelRow, 6));

            tf_ID_Checkout.setText(String.valueOf(checkoutId));
            tf_start_Checkout.setText(startTime);
            tf_end_Checkout.setText(endTime);
            checkBox_Checkout.setSelected("Yes".equalsIgnoreCase(approved));

            for (int i = 0; i < cb_patron_Checkout.getItemCount(); i++) {
                if (cb_patron_Checkout.getItemAt(i).toString().equalsIgnoreCase(patronEmail)) {
                    cb_patron_Checkout.setSelectedIndex(i);
                    break;
                }
            }
            for (int i = 0; i < cb_book_Checkout.getItemCount(); i++) {
                if (cb_book_Checkout.getItemAt(i).toString().equalsIgnoreCase(bookTitle)) {
                    cb_book_Checkout.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void btn_create_CheckoutActionPerformed() {
        Patron patron = (Patron) cb_patron_Checkout.getSelectedItem();
        BookCopy bookCopy = (BookCopy) cb_book_Checkout.getSelectedItem();
        if (patron == null || bookCopy == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn Độc giả và Bản sao sách!");
            return;
        }
        try {
            Checkout checkout = new Checkout();
            checkout.setStart_time(Timestamp.valueOf(tf_start_Checkout.getText().trim()));
            checkout.setEnd_time(Timestamp.valueOf(tf_end_Checkout.getText().trim()));
            checkout.setPatron_id(patron.getId());
            checkout.setBook_copy_id(bookCopy.getId());
            checkout.setIs_returned(checkBox_Checkout.isSelected());

            Response response = controller.createCheckoutController(checkout);
            if (response != null) {
                JOptionPane.showMessageDialog(this, response.getData());
                btn_refresh_CheckoutActionPerformed();
            }
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Định dạng thời gian không hợp lệ (yyyy-MM-dd HH:mm:ss)!");
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_update_CheckoutActionPerformed() {
        String idText = tf_ID_Checkout.getText().trim();
        if (idText.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn phiếu mượn cần cập nhật!");
            return;
        }
        Patron patron = (Patron) cb_patron_Checkout.getSelectedItem();
        BookCopy bookCopy = (BookCopy) cb_book_Checkout.getSelectedItem();
        if (patron == null || bookCopy == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn Độc giả và Bản sao sách!");
            return;
        }
        try {
            Checkout checkout = new Checkout();
            checkout.setId(Integer.parseInt(idText));
            checkout.setStart_time(Timestamp.valueOf(tf_start_Checkout.getText().trim()));
            checkout.setEnd_time(Timestamp.valueOf(tf_end_Checkout.getText().trim()));
            checkout.setPatron_id(patron.getId());
            checkout.setBook_copy_id(bookCopy.getId());
            checkout.setIs_returned(checkBox_Checkout.isSelected());

            Response response = controller.updateCheckoutController(checkout);
            if (response != null) {
                JOptionPane.showMessageDialog(this, response.getData());
                btn_refresh_CheckoutActionPerformed();
            }
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Định dạng thời gian không hợp lệ (yyyy-MM-dd HH:mm:ss)!");
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_delete_CheckoutActionPerformed() {
        String idText = tf_ID_Checkout.getText().trim();
        if (idText.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn phiếu mượn cần xóa!");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this, "Bạn có chắc chắn muốn xóa phiếu mượn ID " + idText + "?", "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            try {
                Response res = controller.deleteCheckoutController(Integer.parseInt(idText));
                if (res != null) {
                    JOptionPane.showMessageDialog(this, res.getData());
                    btn_refresh_CheckoutActionPerformed();
                }
            } catch (RemoteException ex) {
                ex.printStackTrace();
            }
        }
    }

    private void resetTimeFields() {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        Timestamp after = Timestamp.valueOf(LocalDateTime.now().plus(Config.DAY_FOR_BORROW, ChronoUnit.DAYS));
        tf_start_Checkout.setText(now.toString());
        tf_end_Checkout.setText(after.toString());
    }

    private void clearFormFields() {
        tf_ID_Checkout.setText("");
        checkBox_Checkout.setSelected(false);
        resetTimeFields();
    }

    private void btn_refresh_CheckoutActionPerformed() {
        controller.releaseCurrentLock();
        clearFormFields();
        btn_update_Checkout.setEnabled(true);
        btn_delete_Checkout.setEnabled(true);
        showTableCheckout();
        showDataComboBoxPatrons();
        showDataComboBoxBookCopies();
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
