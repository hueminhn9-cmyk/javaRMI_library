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

public class HoldManagePanel extends JPanel {
    private ManagerController controller;
    private TableRowSorter<DefaultTableModel> sorter;

    private JTextField tf_ID_Hold;
    private JComboBox<Patron> cb_patron_Hold;
    private JComboBox<BookCopy> cb_book_Hold;
    private JTextField tf_start_Hold;
    private JTextField tf_end_Hold;

    private JButton btn_create_Hold;
    private JButton btn_update_Hold;
    private JButton btn_delete_Hold;
    private JButton btn_refresh_Hold;

    private JTable tbl_Hold;
    private JScrollPane sp_Hold;
    private JTextField tf_search_Hold;

    public HoldManagePanel(ManagerController controller) {
        this.controller = controller;
        initComponents();
        showTableHold();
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
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1), " Thông Tin Đặt Giữ Sách (Hold) ",
                javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.TOP,
                new Font("Segoe UI", Font.BOLD, 14), new Color(30, 41, 59)
        ));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 10, 8, 10);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        tf_ID_Hold = new JTextField();
        tf_ID_Hold.setEditable(false);
        styleTextField(tf_ID_Hold);

        cb_patron_Hold = new JComboBox<>();
        cb_patron_Hold.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cb_patron_Hold.setPreferredSize(new Dimension(220, 36));

        cb_book_Hold = new JComboBox<>();
        cb_book_Hold.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cb_book_Hold.setPreferredSize(new Dimension(220, 36));

        tf_start_Hold = new JTextField();
        styleTextField(tf_start_Hold);

        tf_end_Hold = new JTextField();
        styleTextField(tf_end_Hold);

        gbc.gridx = 0; gbc.gridy = 0; formCard.add(createLabel("Mã Đặt Giữ (ID):"), gbc);
        gbc.gridx = 1; formCard.add(tf_ID_Hold, gbc);

        gbc.gridx = 0; gbc.gridy = 1; formCard.add(createLabel("Độc Giả (Email):"), gbc);
        gbc.gridx = 1; formCard.add(cb_patron_Hold, gbc);

        gbc.gridx = 0; gbc.gridy = 2; formCard.add(createLabel("Bản Sao Sách:"), gbc);
        gbc.gridx = 1; formCard.add(cb_book_Hold, gbc);

        gbc.gridx = 0; gbc.gridy = 3; formCard.add(createLabel("Thời Gian Bắt Đầu:"), gbc);
        gbc.gridx = 1; formCard.add(tf_start_Hold, gbc);

        gbc.gridx = 0; gbc.gridy = 4; formCard.add(createLabel("Thời Gian Kết Thúc:"), gbc);
        gbc.gridx = 1; formCard.add(tf_end_Hold, gbc);

        JPanel btnPanel = new JPanel(new GridLayout(2, 2, 8, 8));
        btnPanel.setBorder(BorderFactory.createEmptyBorder(12, 0, 12, 0));

        btn_create_Hold = createBtn("Thêm Mới", "/images/add.png", new Color(22, 163, 74));
        btn_create_Hold.addActionListener(e -> btn_create_HoldActionPerformed());

        btn_update_Hold = createBtn("Cập Nhật", "/images/edit.png", new Color(37, 99, 235));
        btn_update_Hold.addActionListener(e -> btn_update_HoldActionPerformed());

        btn_delete_Hold = createBtn("Xóa", "/images/bin.png", new Color(220, 38, 38));
        btn_delete_Hold.addActionListener(e -> btn_delete_HoldActionPerformed());

        btn_refresh_Hold = createBtn("Làm Mới", "/images/refresh.png", new Color(75, 85, 99));
        btn_refresh_Hold.addActionListener(e -> btn_refresh_HoldActionPerformed());

        btnPanel.add(btn_create_Hold);
        btnPanel.add(btn_update_Hold);
        btnPanel.add(btn_delete_Hold);
        btnPanel.add(btn_refresh_Hold);

        gbc.gridx = 0; gbc.gridy = 5; gbc.gridwidth = 2;
        formCard.add(btnPanel, gbc);

        JScrollPane formScroll = new JScrollPane(formCard);
        formScroll.setBorder(null);
        formScroll.setPreferredSize(new Dimension(420, 500));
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

        JLabel searchLabel = new JLabel("Tìm Kiếm Đặt Giữ: ");
        searchLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
        searchLabel.setForeground(new Color(30, 41, 59));

        tf_search_Hold = new JTextField(25);
        styleTextField(tf_search_Hold);
        tf_search_Hold.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applySearch(tf_search_Hold.getText()); }
            @Override public void removeUpdate(DocumentEvent e) { applySearch(tf_search_Hold.getText()); }
            @Override public void changedUpdate(DocumentEvent e) { applySearch(tf_search_Hold.getText()); }
            private void applySearch(String str) {
                if (sorter != null) {
                    if (str == null || str.isEmpty()) sorter.setRowFilter(null);
                    else sorter.setRowFilter(RowFilter.regexFilter("(?i)" + str));
                }
            }
        });

        topBar.add(searchIcon);
        topBar.add(searchLabel);
        topBar.add(tf_search_Hold);

        tablePanel.add(topBar, BorderLayout.NORTH);

        tbl_Hold = new JTable();
        tbl_Hold.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent evt) {
                tbl_HoldMousePressed();
            }
        });
        sp_Hold = new JScrollPane(tbl_Hold);
        tablePanel.add(sp_Hold, BorderLayout.CENTER);

        add(tablePanel, BorderLayout.CENTER);
    }

    public synchronized void showTableHold() {
        try {
            Response response = controller.getHoldsController();
            if (response != null && response.getData() instanceof DefaultTableModel) {
                DefaultTableModel model = (DefaultTableModel) response.getData();
                sorter = new TableRowSorter<>(model);
                tbl_Hold.setModel(model);
                tbl_Hold.setRowSorter(sorter);
                String currentSearch = tf_search_Hold.getText();
                if (currentSearch != null && !currentSearch.isEmpty()) {
                    sorter.setRowFilter(RowFilter.regexFilter("(?i)" + currentSearch));
                }
                tbl_Hold.getTableHeader().setDefaultRenderer(new CustomHeaderRenderer());
                tbl_Hold.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                tbl_Hold.setRowHeight(34);
                tbl_Hold.setDefaultEditor(Object.class, null);
                TableColumn indexColumn = tbl_Hold.getColumnModel().getColumn(0);
                indexColumn.setCellRenderer(new CenteredTableCellRenderer());
                indexColumn.setMaxWidth(80);
                sp_Hold.setViewportView(tbl_Hold);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    public synchronized void showDataComboBoxPatrons() {
        try {
            Response response = controller.getDataComboBoxPatrons();
            cb_patron_Hold.removeAllItems();
            if (response != null && response.getData() instanceof List) {
                List<Patron> list = (List<Patron>) response.getData();
                for (Patron p : list) cb_patron_Hold.addItem(p);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    public synchronized void showDataComboBoxBookCopies() {
        try {
            Response response = controller.getDataComboBoxBookCopies();
            cb_book_Hold.removeAllItems();
            if (response != null && response.getData() instanceof List) {
                List<BookCopy> list = (List<BookCopy>) response.getData();
                for (BookCopy bc : list) cb_book_Hold.addItem(bc);
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    private void tbl_HoldMousePressed() {
        int selectedRow = tbl_Hold.getSelectedRow();
        if (selectedRow != -1) {
            int modelRow = tbl_Hold.convertRowIndexToModel(selectedRow);
            DefaultTableModel model = (DefaultTableModel) tbl_Hold.getModel();

            int holdId = Integer.parseInt(String.valueOf(model.getValueAt(modelRow, 0)));
            if (!controller.acquireLock(this, "hold", holdId)) {
                clearFormFields();
                btn_update_Hold.setEnabled(false);
                btn_delete_Hold.setEnabled(false);
                return;
            }
            btn_update_Hold.setEnabled(true);
            btn_delete_Hold.setEnabled(true);

            String patronEmail = String.valueOf(model.getValueAt(modelRow, 1));
            String bookTitle = String.valueOf(model.getValueAt(modelRow, 3));
            String startTime = String.valueOf(model.getValueAt(modelRow, 4));
            String endTime = String.valueOf(model.getValueAt(modelRow, 5));

            tf_ID_Hold.setText(String.valueOf(holdId));
            tf_start_Hold.setText(startTime);
            tf_end_Hold.setText(endTime);

            for (int i = 0; i < cb_patron_Hold.getItemCount(); i++) {
                if (cb_patron_Hold.getItemAt(i).toString().equalsIgnoreCase(patronEmail)) {
                    cb_patron_Hold.setSelectedIndex(i);
                    break;
                }
            }
            for (int i = 0; i < cb_book_Hold.getItemCount(); i++) {
                if (cb_book_Hold.getItemAt(i).toString().equalsIgnoreCase(bookTitle)) {
                    cb_book_Hold.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void btn_create_HoldActionPerformed() {
        Patron patron = (Patron) cb_patron_Hold.getSelectedItem();
        BookCopy bookCopy = (BookCopy) cb_book_Hold.getSelectedItem();
        if (patron == null || bookCopy == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn Độc giả và Bản sao sách!");
            return;
        }
        try {
            Hold hold = new Hold();
            hold.setStart_time(Timestamp.valueOf(tf_start_Hold.getText().trim()));
            hold.setEnd_time(Timestamp.valueOf(tf_end_Hold.getText().trim()));
            hold.setPatron_id(patron.getId());
            hold.setBook_copy_id(bookCopy.getId());

            Response response = controller.createHoldController(hold);
            if (response != null) {
                JOptionPane.showMessageDialog(this, response.getData());
                btn_refresh_HoldActionPerformed();
            }
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Định dạng thời gian không hợp lệ (yyyy-MM-dd HH:mm:ss)!");
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_update_HoldActionPerformed() {
        String idText = tf_ID_Hold.getText().trim();
        if (idText.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn phiếu đặt giữ cần cập nhật!");
            return;
        }
        Patron patron = (Patron) cb_patron_Hold.getSelectedItem();
        BookCopy bookCopy = (BookCopy) cb_book_Hold.getSelectedItem();
        if (patron == null || bookCopy == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn Độc giả và Bản sao sách!");
            return;
        }
        try {
            Hold hold = new Hold();
            hold.setId(Integer.parseInt(idText));
            hold.setStart_time(Timestamp.valueOf(tf_start_Hold.getText().trim()));
            hold.setEnd_time(Timestamp.valueOf(tf_end_Hold.getText().trim()));
            hold.setPatron_id(patron.getId());
            hold.setBook_copy_id(bookCopy.getId());

            Response response = controller.updateHoldController(hold);
            if (response != null) {
                JOptionPane.showMessageDialog(this, response.getData());
                btn_refresh_HoldActionPerformed();
            }
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Định dạng thời gian không hợp lệ (yyyy-MM-dd HH:mm:ss)!");
        } catch (RemoteException ex) {
            ex.printStackTrace();
        }
    }

    private void btn_delete_HoldActionPerformed() {
        String idText = tf_ID_Hold.getText().trim();
        if (idText.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn phiếu đặt giữ cần xóa!");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this, "Bạn có chắc chắn muốn xóa phiếu đặt giữ ID " + idText + "?", "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            try {
                Response res = controller.deleteHoldController(Integer.parseInt(idText));
                if (res != null) {
                    JOptionPane.showMessageDialog(this, res.getData());
                    btn_refresh_HoldActionPerformed();
                }
            } catch (RemoteException ex) {
                ex.printStackTrace();
            }
        }
    }

    private void resetTimeFields() {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        Timestamp after = Timestamp.valueOf(LocalDateTime.now().plus(Config.DAY_FOR_BORROW, ChronoUnit.DAYS));
        tf_start_Hold.setText(now.toString());
        tf_end_Hold.setText(after.toString());
    }

    private void clearFormFields() {
        tf_ID_Hold.setText("");
        resetTimeFields();
    }

    private void btn_refresh_HoldActionPerformed() {
        controller.releaseCurrentLock();
        clearFormFields();
        btn_update_Hold.setEnabled(true);
        btn_delete_Hold.setEnabled(true);
        showTableHold();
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
