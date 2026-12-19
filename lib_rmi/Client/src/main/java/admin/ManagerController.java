package admin;

import common.model.*;
import common.rmi.*;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.rmi.Naming;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ManagerController {
    LibraryRemote libraryRemote;
    ClientInterface callbackObj;

    // Distributed edit lock state for the current admin session
    private Log currentLog;
    private final String clientIp;
    private String sessionOwnerTag;
    private final String sessionSuffix = UUID.randomUUID().toString().substring(0, 6);

    public ManagerController() {
        this.clientIp = resolveLocalIp();
        this.sessionOwnerTag = "manage#" + sessionSuffix;
        connectToServer(null);
    }

    public ManagerController(ClientInterface client) {
        this.clientIp = resolveLocalIp();
        this.sessionOwnerTag = "manage#" + sessionSuffix;
        connectToServer(client);
    }

    private void connectToServer(ClientInterface client) {
        try {
            configureClientHostname();
            libraryRemote = (LibraryRemote) Naming.lookup("rmi://" + Config.IP_SERVER + ":" + Config.PORT_SERVER + "/api");

            if (client != null) {
                callbackObj = client;
                libraryRemote.registerForCallback(callbackObj);
                System.out.println("Registered for callback.");
            }
        } catch (NotBoundException | MalformedURLException | RemoteException e) {
            JOptionPane.showMessageDialog(null, "Error to Connect with Server: " + e.getMessage(), "Error", JOptionPane.WARNING_MESSAGE);
            throw new RuntimeException(e);
        }
    }

    private String resolveLocalIp() {
        try {
            if (Config.IP_CLIENT != null && !Config.IP_CLIENT.trim().isEmpty()) {
                return Config.IP_CLIENT.trim();
            }
            String host = InetAddress.getLocalHost().getHostAddress();
            return (host == null || host.isEmpty()) ? "Unknown" : host;
        } catch (Exception e) {
            return "Unknown";
        }
    }

    private void configureClientHostname() {
        if (Config.IP_CLIENT != null && !Config.IP_CLIENT.trim().isEmpty()) {
            System.setProperty("java.rmi.server.hostname", Config.IP_CLIENT.trim());
        } else if (!"localhost".equalsIgnoreCase(Config.IP_SERVER) && !"127.0.0.1".equals(Config.IP_SERVER)) {
            if (!"Unknown".equals(clientIp)) {
                System.setProperty("java.rmi.server.hostname", clientIp);
            }
        }
    }

    public void setOwnerUsername(String username) {
        if (username != null && !username.trim().isEmpty()) {
            this.sessionOwnerTag = username.trim() + "#" + sessionSuffix;
        }
    }

    /**
     * Acquire distributed edit lock for (tableName, recordId).
     * Returns false and shows warning if another user/machine is currently editing this record.
     */
    public synchronized boolean acquireLock(Component parent, String tableName, int recordId) {
        try {
            if (libraryRemote.checkLogForOwner(tableName, recordId, clientIp, sessionOwnerTag)) {
                JOptionPane.showMessageDialog(
                        parent,
                        "Bạn không thể thao tác với bản ghi này! Có người dùng khác đang chỉnh sửa bản ghi này!",
                        "Cảnh báo khóa bản ghi",
                        JOptionPane.WARNING_MESSAGE
                );
                return false;
            }

            Timestamp now = new Timestamp(System.currentTimeMillis());
            if (currentLog == null) {
                currentLog = new Log(clientIp, sessionOwnerTag, tableName, recordId, now);
                currentLog.setId(libraryRemote.createLog(currentLog, false));
            } else if (!tableName.equals(currentLog.getTable_name())) {
                releaseCurrentLock();
                currentLog = new Log(clientIp, sessionOwnerTag, tableName, recordId, now);
                currentLog.setId(libraryRemote.createLog(currentLog, false));
            } else if (currentLog.getCol_id() != recordId) {
                int oldColId = currentLog.getCol_id();
                currentLog.setCol_id(recordId);
                currentLog.setTime_start(now);
                if (currentLog.getId() > 0) {
                    libraryRemote.updateLog(currentLog, false);
                } else {
                    libraryRemote.updateLogByTarget(tableName, oldColId, currentLog, false);
                }
            }
            return true;
        } catch (RemoteException e) {
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Release any edit lock currently held by this admin session.
     */
    public synchronized void releaseCurrentLock() {
        if (currentLog != null) {
            try {
                if (currentLog.getId() > 0) {
                    libraryRemote.deleteLog(currentLog.getId(), false);
                } else {
                    libraryRemote.deleteLogByTarget(
                            currentLog.getTable_name(),
                            currentLog.getCol_id(),
                            clientIp,
                            sessionOwnerTag,
                            false
                    );
                }
            } catch (RemoteException e) {
                e.printStackTrace();
            } finally {
                currentLog = null;
            }
        }
    }

    // CRUD - Book
    public Response getBooksController() throws RemoteException {
        return libraryRemote.getBooks();
    }

    public Response createBookController(Book book, int author_id) throws RemoteException, SQLException {
        return libraryRemote.createBook(book, author_id, false);
    }

    public Response deleteBookController(int book_id) throws RemoteException {
        return libraryRemote.deleteBook(book_id, false);
    }

    public Response updateBookController(Book book, int authorId) throws RemoteException {
        return libraryRemote.updateBook(book, authorId, false);
    }

    // CRUD - Author
    public Response getAuthorsController() throws RemoteException {
        return libraryRemote.getAuthors();
    }

    public Response createAuthorController(Author author) throws RemoteException {
        return libraryRemote.createAuthor(author, false);
    }

    public Response updateAuthorController(Author author) throws RemoteException {
        return libraryRemote.updateAuthor(author, false);
    }

    public Response deleteAuthorController(int authorId) throws RemoteException {
        return libraryRemote.deleteAuthor(authorId, false);
    }

    // CRUD - Category
    public Response getCategoriesController() throws RemoteException {
        return libraryRemote.getCategories();
    }

    public Response createCategoryController(Category category) throws RemoteException {
        return libraryRemote.createCategory(category, false);
    }

    public Response updateCategoryController(Category category) throws RemoteException {
        return libraryRemote.updateCategory(category, false);
    }

    public Response deleteCategoryController(int categoryId) throws RemoteException {
        return libraryRemote.deleteCategory(categoryId, false);
    }

    // CRUD - Published
    public Response getPublishedController() throws RemoteException {
        return libraryRemote.getPublished();
    }

    public Response createPublishedController(Published published) throws RemoteException {
        return libraryRemote.createPublished(published, false);
    }

    public Response updatePublishedController(Published published) throws RemoteException {
        return libraryRemote.updatePublished(published, false);
    }

    public Response deletePublishedController(int publishedId) throws RemoteException {
        return libraryRemote.deletePublished(publishedId, false);
    }

    // CRUD - Book Copy
    public Response getBooksCopyController() throws RemoteException {
        return libraryRemote.getBooksCopy();
    }

    public Response createBookCopyController(BookCopy bookCopy) throws RemoteException {
        return libraryRemote.createBookCopy(bookCopy, false);
    }

    public Response updateBookCopyController(BookCopy bookCopy) throws RemoteException {
        return libraryRemote.updateBookCopy(bookCopy, false);
    }

    public Response deleteBookCopyController(int bookCopyId) throws RemoteException {
        return libraryRemote.deleteBookCopy(bookCopyId, false);
    }

    // CRUD - Hold
    public Response createHoldController(Hold hold) throws RemoteException {
        return libraryRemote.createHold(hold, false);
    }

    public Response getHoldsController() throws RemoteException {
        return libraryRemote.getHolds();
    }

    public Response updateHoldController(Hold hold) throws RemoteException {
        return libraryRemote.updateHold(hold, false);
    }

    public Response deleteHoldController(int holdId) throws RemoteException {
        return libraryRemote.deleteHold(holdId, false);
    }

    // CRUD - Checkout
    public Response getCheckoutsController() throws RemoteException {
        return libraryRemote.getCheckouts();
    }

    public Response updateCheckoutController(Checkout checkout) throws RemoteException {
        return libraryRemote.updateCheckout(checkout, false);
    }

    public Response createCheckoutController(Checkout checkout) throws RemoteException {
        return libraryRemote.createCheckout(checkout, false);
    }

    public Response deleteCheckoutController(int checkoutId) throws RemoteException {
        return libraryRemote.deleteCheckout(checkoutId, false);
    }

    // CRUD - Notification
    public Response getNotificationsController() throws RemoteException {
        return libraryRemote.getNotifications();
    }

    public Response createNotificationController(Notification notification) throws RemoteException {
        return libraryRemote.createNotification(notification, false);
    }

    public Response updateNotificationController(Notification notification) throws RemoteException {
        return libraryRemote.updateNotification(notification, false);
    }

    public Response deleteNotificationController(int notificationId) throws RemoteException {
        return libraryRemote.deleteNotification(notificationId, false);
    }

    // CRUD - Patron Account
    public Response getPatronsController() throws RemoteException {
        return libraryRemote.getPatrons();
    }

    public Response updatePatronController(Patron patron) throws RemoteException {
        return libraryRemote.updatePatron(patron, false);
    }

    public Response createPatronController(Patron patron) throws RemoteException {
        return libraryRemote.createPatron(patron, false);
    }

    public Response deleteControllerPatron(int patronId) throws RemoteException {
        return libraryRemote.deletePatron(patronId, false);
    }

    // CRUD - History
    public Response getHistoryController() throws RemoteException {
        return libraryRemote.getHistory();
    }

    // Log
    public int createLog(Log log) throws RemoteException {
        return libraryRemote.createLog(log, false);
    }

    public void updateLog(Log log) throws RemoteException {
        libraryRemote.updateLog(log, false);
    }

    public void deleteLog(int id) throws RemoteException {
        libraryRemote.deleteLog(id, false);
    }

    public void exit() throws RemoteException {
        releaseCurrentLock();
        if (libraryRemote != null) {
            try {
                libraryRemote.deleteLogsByOwner(clientIp, sessionOwnerTag, false);
            } catch (Exception ignored) {
            }
            if (callbackObj != null) {
                libraryRemote.unregisterForCallback(callbackObj);
            }
        }
    }

    public boolean checkLog(String table_name, int col_id) throws RemoteException {
        return libraryRemote.checkLog(table_name, col_id);
    }

    // Common table -> model list mappers
    private static List<Category> getTableDataCategory(DefaultTableModel model) {
        List<Category> dataList = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int column = 0; column < model.getColumnCount(); column++) {
                rowData[column] = model.getValueAt(row, column);
            }
            dataList.add(new Category(rowData));
        }
        return dataList;
    }

    private static List<Published> getTableDataPublished(DefaultTableModel model) {
        List<Published> dataList = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int column = 0; column < model.getColumnCount(); column++) {
                rowData[column] = model.getValueAt(row, column);
            }
            dataList.add(new Published(rowData));
        }
        return dataList;
    }

    private static List<Author> getTableDataAuthor(DefaultTableModel model) {
        List<Author> dataList = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int column = 0; column < model.getColumnCount(); column++) {
                rowData[column] = model.getValueAt(row, column);
            }
            dataList.add(new Author(rowData));
        }
        return dataList;
    }

    private static List<BookCopy> getTableDataBookCopy(DefaultTableModel model) {
        List<BookCopy> dataList = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int column = 0; column < model.getColumnCount(); column++) {
                rowData[column] = model.getValueAt(row, column);
            }
            dataList.add(new BookCopy(rowData));
        }
        return dataList;
    }

    private static List<Book> getTableDataBooks(DefaultTableModel model) {
        List<Book> dataList = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int column = 0; column < model.getColumnCount(); column++) {
                rowData[column] = model.getValueAt(row, column);
            }
            dataList.add(new Book(rowData));
        }
        return dataList;
    }

    private static List<Patron> getTableDataPatron(DefaultTableModel model) {
        List<Patron> dataList = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int column = 0; column < model.getColumnCount(); column++) {
                rowData[column] = model.getValueAt(row, column);
            }
            dataList.add(new Patron(rowData));
        }
        return dataList;
    }

    public Response getDataComboBoxCategories() throws RemoteException {
        Response response = libraryRemote.getCategories();
        if (response.getStatus() == 100) return response;
        return new Response(200, getTableDataCategory((DefaultTableModel) response.getData()));
    }

    public Response getDataComboBoxPublished() throws RemoteException {
        Response response = libraryRemote.getPublished();
        if (response.getStatus() == 100) return response;
        return new Response(200, getTableDataPublished((DefaultTableModel) response.getData()));
    }

    public Response getDataComboBoxAuthors() throws RemoteException {
        Response response = libraryRemote.getAuthors();
        if (response.getStatus() == 100) return response;
        return new Response(200, getTableDataAuthor((DefaultTableModel) response.getData()));
    }

    public Response getDataComboBoxBooks() throws RemoteException {
        Response response = libraryRemote.getBooks();
        if (response.getStatus() == 100) return response;
        return new Response(200, getTableDataBooks((DefaultTableModel) response.getData()));
    }

    public Response getDataComboBoxBookCopies() throws RemoteException {
        Response response = libraryRemote.getBooksCopy();
        if (response.getStatus() == 100) return response;
        return new Response(200, getTableDataBookCopy((DefaultTableModel) response.getData()));
    }

    public Response getDataComboBoxPatrons() throws RemoteException {
        Response response = libraryRemote.getPatrons();
        if (response.getStatus() == 100) return response;
        return new Response(200, getTableDataPatron((DefaultTableModel) response.getData()));
    }
}
