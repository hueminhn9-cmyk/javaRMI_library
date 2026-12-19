package server.rmi;

import common.model.*;
import common.rmi.*;
import server.db.DBConnection;

import javax.swing.table.DefaultTableModel;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.UnknownHostException;
import java.rmi.Naming;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.sql.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Vector;

public class LibraryImpl extends UnicastRemoteObject implements LibraryRemote {
    private String ipAddress;
    private Connection conn;
    private final List<ClientInterface> clientList = new ArrayList<>();
    private LibraryRemote server2;

    @FunctionalInterface
    private interface RemoteSyncTask {
        void run(LibraryRemote peer) throws RemoteException;
    }

    public LibraryImpl() throws SQLException, RemoteException, UnknownHostException {
        super();
        try {
            ipAddress = InetAddress.getLocalHost().getHostAddress();
        } catch (Exception e) {
            ipAddress = "127.0.0.1";
        }
        conn = new DBConnection().getConnect();
    }

    private synchronized void checkConnection() throws SQLException {
        if (conn == null || conn.isClosed()) {
            conn = new DBConnection().getConnect();
        }
    }

    @Override
    public synchronized void registerForCallback(ClientInterface callbackClientObject) throws RemoteException {
        if (callbackClientObject != null && !(clientList.contains(callbackClientObject))) {
            clientList.add(callbackClientObject);
            System.out.println(">> Registered new RMI Client callback successfully. Total clients: " + clientList.size());
        }
    }

    @Override
    public synchronized void unregisterForCallback(ClientInterface callbackClientObject) throws RemoteException {
        if (clientList.remove(callbackClientObject)) {
            System.out.println(">> Unregistered RMI Client callback successfully. Total clients: " + clientList.size());
        } else {
            System.out.println(">> Unregister warning: Client callback was not registered.");
        }
    }

    private synchronized void doCallbacks(NOTIFY notify) {
        System.out.println(">> Initiating real-time callbacks: " + notify.toString());
        List<ClientInterface> deadClients = new ArrayList<>();
        List<ClientInterface> snapshot = new ArrayList<>(clientList);

        for (int i = 0; i < snapshot.size(); i++) {
            ClientInterface nextClient = snapshot.get(i);
            try {
                nextClient.notify(notify);
                System.out.println("   [Callback Sent -> Client " + (i + 1) + "]: " + notify.toString());
            } catch (Exception e) {
                System.err.println("   Removing unreachable callback client " + (i + 1) + ": " + e.getMessage());
                deadClients.add(nextClient);
            }
        }
        if (!deadClients.isEmpty()) {
            clientList.removeAll(deadClients);
        }
    }

    // ========================================================
    // Peer Server-to-Server Synchronization
    // ========================================================

    public synchronized LibraryRemote server2() {
        if (Config.IP_SERVER_2 == null || Config.IP_SERVER_2.trim().isEmpty()) {
            return null;
        }
        String peerIp = Config.IP_SERVER_2.trim();
        int peerPort = Config.PORT_SERVER_2 != null ? Config.PORT_SERVER_2 : 1234;

        // Guard against connecting to ourselves
        if ((peerIp.equalsIgnoreCase(Config.IP_SERVER)
                || ("localhost".equalsIgnoreCase(peerIp) && "127.0.0.1".equals(Config.IP_SERVER))
                || ("127.0.0.1".equals(peerIp) && "localhost".equalsIgnoreCase(Config.IP_SERVER)))
                && peerPort == Config.PORT_SERVER) {
            return null;
        }

        if (server2 == null) {
            String peerUrl = "rmi://" + peerIp + ":" + peerPort + "/api";
            try {
                server2 = (LibraryRemote) Naming.lookup(peerUrl);
                System.out.println(">> Connected to Peer RMI Server: " + peerUrl);
            } catch (NotBoundException | MalformedURLException | RemoteException e) {
                System.err.println(">> Peer RMI Server not available (" + peerUrl + "): " + e.getMessage());
                server2 = null;
            }
        }
        return server2;
    }

    private void syncToPeer(boolean isCallFromSever, RemoteSyncTask task) {
        if (isCallFromSever) {
            return;
        }
        LibraryRemote peer = server2();
        if (peer == null) {
            return;
        }
        try {
            task.run(peer);
        } catch (RemoteException firstEx) {
            // Peer might have restarted; clear cached stub and retry once
            System.err.println(">> Peer sync failed, retrying lookup once: " + firstEx.getMessage());
            synchronized (this) {
                server2 = null;
            }
            peer = server2();
            if (peer != null) {
                try {
                    task.run(peer);
                } catch (RemoteException retryEx) {
                    System.err.println(">> Peer sync retry failed: " + retryEx.getMessage());
                    synchronized (this) {
                        server2 = null;
                    }
                }
            }
        }
    }

    // ========================================================
    // Manage Views / Table Models (Thread-safe local collections)
    // ========================================================

    @Override
    public synchronized Response getBooks() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT book.id, book.title, category.name AS category, author.name AS author " +
                "FROM book " +
                "LEFT JOIN book_author ON book.id = book_author.book_id " +
                "LEFT JOIN author ON book_author.author_id = author.id " +
                "LEFT JOIN category ON book.category_id = category.id ORDER BY book.id";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Book ID", "Book Title", "Category", "Author");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("title"));
                    row.add(localRst.getString("category"));
                    row.add(localRst.getString("author"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getBooks: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getBooksForSearch() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT book_copy.id, book.title, category.name AS 'category', " +
                "author.name AS 'author', published.name AS 'published', book_copy.year_published " +
                "FROM book " +
                "LEFT JOIN book_author ON book.id = book_author.book_id " +
                "LEFT JOIN author ON book_author.author_id = author.id " +
                "LEFT JOIN category ON book.category_id = category.id " +
                "INNER JOIN book_copy ON book.id = book_copy.book_id " +
                "INNER JOIN published ON book_copy.published_id = published.id " +
                "WHERE book_copy.id NOT IN (SELECT book_copy_id FROM checkout WHERE is_returned = 0) " +
                "ORDER BY book_copy.id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "ID", "Book Title", "Category", "Author", "Published", "Year");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("title"));
                    row.add(localRst.getString("category"));
                    row.add(localRst.getString("author"));
                    row.add(localRst.getString("published"));
                    row.add(localRst.getString("year_published"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getBooksForSearch: " + e);
            return new Response(100, "Lỗi kết nối CSDL: " + e.getMessage());
        }
    }

    @Override
    public synchronized Response getCheckoutsClient(int patron_id) throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT c.id, b.title AS book_title, c.start_time AS borrowed_date, " +
                "c.end_time AS returned_date, c.is_returned AS borrow_status " +
                "FROM checkout c " +
                "INNER JOIN book_copy bc ON c.book_copy_id = bc.id " +
                "INNER JOIN book b ON bc.book_id = b.id " +
                "WHERE c.patron_id = ? " +
                "ORDER BY c.id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setInt(1, patron_id);
                try (ResultSet localRst = localPst.executeQuery()) {
                    Collections.addAll(localTitle, "ID", "Book Title", "Borrowed Date", "Returned Date", "Status");
                    while (localRst.next()) {
                        Vector<Object> row = new Vector<>();
                        row.add(localRst.getInt("id"));
                        row.add(localRst.getString("book_title"));
                        row.add(localRst.getString("borrowed_date"));
                        row.add(localRst.getString("returned_date"));
                        row.add(localRst.getBoolean("borrow_status") ? "Returned" : "Borrowing");
                        localData.add(row);
                    }
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getCheckoutsClient: " + e);
            return new Response(100, "Lỗi kết nối CSDL: " + e.getMessage());
        }
    }

    @Override
    public synchronized Response getAuthors() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT a.id, a.name FROM author a ORDER BY a.id";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Author ID", "Author Name");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("name"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getAuthors: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getCategories() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT c.id, c.name FROM category c ORDER BY c.id";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Category ID", "Category Name");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("name"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getCategories: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getPublished() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT p.id, p.name FROM published p ORDER BY p.id";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Published ID", "Published Name");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("name"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getPublished: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getBooksCopy() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT bc.id, b.title, bc.year_published, p.name AS publisher, " +
                "CASE WHEN EXISTS (SELECT 1 FROM checkout c WHERE c.book_copy_id = bc.id AND c.is_returned = 0) " +
                "THEN 'Đang mượn' ELSE 'Khả dụng' END AS status " +
                "FROM book_copy bc " +
                "INNER JOIN book b ON bc.book_id = b.id " +
                "INNER JOIN published p ON bc.published_id = p.id " +
                "ORDER BY bc.id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Book Copy ID", "Book Title", "Year Public", "Published Name", "Status");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("title"));
                    row.add(localRst.getInt("year_published"));
                    row.add(localRst.getString("publisher"));
                    row.add(localRst.getString("status"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getBooksCopy: " + e);
            return new Response(100, e.toString());
        }
    }

    @Override
    public synchronized Response getHolds() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT h.id, pa.email, CONCAT(pa.first_name, ' ', pa.last_name) AS fullname, " +
                "b.title, h.start_time, h.end_time " +
                "FROM hold AS h " +
                "INNER JOIN patron_account AS pa ON pa.id = h.patron_id " +
                "INNER JOIN book_copy AS bc ON bc.id = h.book_copy_id " +
                "INNER JOIN book AS b ON b.id = bc.book_id " +
                "ORDER BY h.id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Hold ID", "Patron Email", "Patron Name", "Book Title", "Time start", "Time end");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("email"));
                    row.add(localRst.getString("fullname"));
                    row.add(localRst.getString("title"));
                    row.add(localRst.getTimestamp("start_time"));
                    row.add(localRst.getTimestamp("end_time"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getHolds: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getCheckouts() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT c.id, pa.email, CONCAT(pa.first_name, ' ', pa.last_name) AS fullname, " +
                "b.title, c.start_time, c.end_time, c.is_returned " +
                "FROM checkout AS c " +
                "INNER JOIN patron_account AS pa ON pa.id = c.patron_id " +
                "INNER JOIN book_copy AS bc ON bc.id = c.book_copy_id " +
                "INNER JOIN book AS b ON b.id = bc.book_id " +
                "ORDER BY c.id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "ID", "Patron Email", "Patron Name", "Book Title", "Time start", "Time end", "Approved");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("email"));
                    row.add(localRst.getString("fullname"));
                    row.add(localRst.getString("title"));
                    row.add(localRst.getTimestamp("start_time"));
                    row.add(localRst.getTimestamp("end_time"));
                    row.add(localRst.getBoolean("is_returned") ? "Yes" : "No");
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getCheckouts: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getNotifications() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT n.id, n.sent_at, n.message, pa.email " +
                "FROM notification AS n " +
                "INNER JOIN patron_account AS pa ON pa.id = n.patron_id ORDER BY n.id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Notification ID", "Sent At", "Message", "Patron Email");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getTimestamp("sent_at"));
                    row.add(localRst.getString("message"));
                    row.add(localRst.getString("email"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getNotifications: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getPatrons() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT * FROM patron_account p ORDER BY p.id";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Patron ID", "First Name", "Last Name", "Email", "Status", "Role");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getInt("id"));
                    row.add(localRst.getString("first_name"));
                    row.add(localRst.getString("last_name"));
                    row.add(localRst.getString("email"));
                    row.add(localRst.getBoolean("status") ? "Available" : "Unavailable");
                    row.add(localRst.getString("role"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getPatrons: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response getHistory() throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT * FROM db_log ORDER BY id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query);
                 ResultSet localRst = localPst.executeQuery()) {
                Collections.addAll(localTitle, "Table Name", "Action", "Time");
                while (localRst.next()) {
                    Vector<Object> row = new Vector<>();
                    row.add(localRst.getString("table_name"));
                    row.add(localRst.getString("action"));
                    row.add(localRst.getTimestamp("timestamp"));
                    localData.add(row);
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getHistory: " + e);
            return new Response(100, null);
        }
    }

    // ========================================================
    // CRUD Book Operations
    // ========================================================

    @Override
    public synchronized Response createBook(Book book, int author_id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int bookId = book.getId();
            if (isCallFromSever && bookId > 0) {
                String insertBookQuery = "INSERT INTO book (id, title, category_id) VALUES (?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE title = VALUES(title), category_id = VALUES(category_id)";
                try (PreparedStatement insertBookStatement = conn.prepareStatement(insertBookQuery)) {
                    insertBookStatement.setInt(1, bookId);
                    insertBookStatement.setString(2, book.getTitle());
                    insertBookStatement.setInt(3, book.getCategory_id());
                    insertBookStatement.executeUpdate();
                }
            } else {
                String insertBookQuery = "INSERT INTO book (title, category_id) VALUES (?, ?)";
                try (PreparedStatement insertBookStatement = conn.prepareStatement(insertBookQuery, Statement.RETURN_GENERATED_KEYS)) {
                    insertBookStatement.setString(1, book.getTitle());
                    insertBookStatement.setInt(2, book.getCategory_id());
                    insertBookStatement.executeUpdate();
                    try (ResultSet generatedKeys = insertBookStatement.getGeneratedKeys()) {
                        if (generatedKeys.next()) {
                            bookId = generatedKeys.getInt(1);
                            book.setId(bookId);
                        } else {
                            return new Response(100, "Failed to obtain generated book ID.");
                        }
                    }
                }
            }

            String insertBookAuthorQuery = "INSERT INTO book_author (book_id, author_id) VALUES (?, ?) " +
                    "ON DUPLICATE KEY UPDATE author_id = VALUES(author_id)";
            try (PreparedStatement insertBookAuthorStatement = conn.prepareStatement(insertBookAuthorQuery)) {
                insertBookAuthorStatement.setInt(1, bookId);
                insertBookAuthorStatement.setInt(2, author_id);
                insertBookAuthorStatement.executeUpdate();
            }

            syncToPeer(isCallFromSever, peer -> peer.createBook(book, author_id, true));

            doCallbacks(NOTIFY.UPDATE_BOOK);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Created new book successfully!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getBook(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updateBook(Book book, int author_id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String updateBookQuery = "UPDATE book SET title = ?, category_id = ? WHERE id = ?";
            try (PreparedStatement updateBookStatement = conn.prepareStatement(updateBookQuery)) {
                updateBookStatement.setString(1, book.getTitle());
                updateBookStatement.setInt(2, book.getCategory_id());
                updateBookStatement.setInt(3, book.getId());
                updateBookStatement.executeUpdate();
            }

            String updateBookAuthorQuery = "UPDATE book_author SET author_id = ? WHERE book_id = ?";
            try (PreparedStatement updateBookAuthorStatement = conn.prepareStatement(updateBookAuthorQuery)) {
                updateBookAuthorStatement.setInt(1, author_id);
                updateBookAuthorStatement.setInt(2, book.getId());
                int affected = updateBookAuthorStatement.executeUpdate();
                if (affected == 0) {
                    try (PreparedStatement ins = conn.prepareStatement("INSERT IGNORE INTO book_author (book_id, author_id) VALUES (?, ?)")) {
                        ins.setInt(1, book.getId());
                        ins.setInt(2, author_id);
                        ins.executeUpdate();
                    }
                }
            }

            deleteLogsForRecord("book", book.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateBook(book, author_id, true));

            doCallbacks(NOTIFY.UPDATE_BOOK);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Updated book successfully!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteBook(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            try (PreparedStatement deleteBookCopyStatement = conn.prepareStatement("DELETE FROM book_copy WHERE book_id = ?")) {
                deleteBookCopyStatement.setInt(1, id);
                deleteBookCopyStatement.executeUpdate();
            }
            try (PreparedStatement deleteBookAuthorStatement = conn.prepareStatement("DELETE FROM book_author WHERE book_id = ?")) {
                deleteBookAuthorStatement.setInt(1, id);
                deleteBookAuthorStatement.executeUpdate();
            }

            int rowsAffected;
            try (PreparedStatement deleteBookStatement = conn.prepareStatement("DELETE FROM book WHERE id = ?")) {
                deleteBookStatement.setInt(1, id);
                rowsAffected = deleteBookStatement.executeUpdate();
            }

            deleteLogsForRecord("book", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteBook(id, true));

            if (rowsAffected > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_BOOK);
                doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Deleted book successfully!");
            } else {
                return new Response(100, "Book ID " + id + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Author Operations
    // ========================================================

    @Override
    public synchronized Response createAuthor(Author author, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String normName = author.getName() != null ? author.getName().replaceAll("\\s+", " ").trim() : "";
            if (normName.isEmpty()) {
                return new Response(100, "Tên tác giả không được để trống!");
            }

            String checkQuery = "SELECT id FROM author WHERE LOWER(TRIM(name)) = LOWER(?)";
            try (PreparedStatement checkStm = conn.prepareStatement(checkQuery)) {
                checkStm.setString(1, normName);
                try (ResultSet checkRs = checkStm.executeQuery()) {
                    if (checkRs.next()) {
                        int existingId = checkRs.getInt("id");
                        return new Response(200, "Tác giả '" + normName + "' đã có sẵn trong CSDL (ID: " + existingId + ")");
                    }
                }
            }

            if (isCallFromSever && author.getId() > 0) {
                String insertAuthorQuery = "INSERT INTO author (id, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)";
                try (PreparedStatement insertAuthorStatement = conn.prepareStatement(insertAuthorQuery)) {
                    insertAuthorStatement.setInt(1, author.getId());
                    insertAuthorStatement.setString(2, normName);
                    insertAuthorStatement.executeUpdate();
                }
            } else {
                String insertAuthorQuery = "INSERT INTO author (name) VALUES (?)";
                try (PreparedStatement insertAuthorStatement = conn.prepareStatement(insertAuthorQuery, Statement.RETURN_GENERATED_KEYS)) {
                    insertAuthorStatement.setString(1, normName);
                    insertAuthorStatement.executeUpdate();
                    try (ResultSet keys = insertAuthorStatement.getGeneratedKeys()) {
                        if (keys.next()) {
                            author.setId(keys.getInt(1));
                        }
                    }
                }
            }

            author.setName(normName);
            syncToPeer(isCallFromSever, peer -> peer.createAuthor(author, true));

            doCallbacks(NOTIFY.UPDATE_AUTHOR);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Tạo tác giả mới thành công!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getAuthor(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updateAuthor(Author author, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String normName = author.getName() != null ? author.getName().replaceAll("\\s+", " ").trim() : "";
            String updateAuthorQuery = "UPDATE author SET name = ? WHERE id = ?";
            try (PreparedStatement updateAuthorStatement = conn.prepareStatement(updateAuthorQuery)) {
                updateAuthorStatement.setString(1, normName);
                updateAuthorStatement.setInt(2, author.getId());
                updateAuthorStatement.executeUpdate();
            }

            deleteLogsForRecord("author", author.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateAuthor(author, true));

            doCallbacks(NOTIFY.UPDATE_AUTHOR);
            doCallbacks(NOTIFY.UPDATE_BOOK);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Updated author successfully!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteAuthor(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsAffected;
            try (PreparedStatement deleteAuthorStatement = conn.prepareStatement("DELETE FROM author WHERE id = ?")) {
                deleteAuthorStatement.setInt(1, id);
                rowsAffected = deleteAuthorStatement.executeUpdate();
            }

            deleteLogsForRecord("author", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteAuthor(id, true));

            if (rowsAffected > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_AUTHOR);
                doCallbacks(NOTIFY.UPDATE_BOOK);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Deleted author successfully!");
            } else {
                return new Response(100, "Author ID " + id + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Category Operations
    // ========================================================

    @Override
    public synchronized Response createCategory(Category category, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String normName = category.getName() != null ? category.getName().replaceAll("\\s+", " ").trim() : "";
            if (normName.isEmpty()) {
                return new Response(100, "Tên thể loại không được để trống!");
            }

            String checkQuery = "SELECT id FROM category WHERE LOWER(TRIM(name)) = LOWER(?)";
            try (PreparedStatement checkStm = conn.prepareStatement(checkQuery)) {
                checkStm.setString(1, normName);
                try (ResultSet checkRs = checkStm.executeQuery()) {
                    if (checkRs.next()) {
                        int existingId = checkRs.getInt("id");
                        return new Response(200, "Thể loại '" + normName + "' đã có sẵn trong CSDL (ID: " + existingId + ")");
                    }
                }
            }

            if (isCallFromSever && category.getId() > 0) {
                String createCategoryQuery = "INSERT INTO category (id, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)";
                try (PreparedStatement createCategoryStatement = conn.prepareStatement(createCategoryQuery)) {
                    createCategoryStatement.setInt(1, category.getId());
                    createCategoryStatement.setString(2, normName);
                    createCategoryStatement.executeUpdate();
                }
            } else {
                String createCategoryQuery = "INSERT INTO category (name) VALUES (?)";
                try (PreparedStatement createCategoryStatement = conn.prepareStatement(createCategoryQuery, Statement.RETURN_GENERATED_KEYS)) {
                    createCategoryStatement.setString(1, normName);
                    createCategoryStatement.executeUpdate();
                    try (ResultSet keys = createCategoryStatement.getGeneratedKeys()) {
                        if (keys.next()) {
                            category.setId(keys.getInt(1));
                        }
                    }
                }
            }

            category.setName(normName);
            syncToPeer(isCallFromSever, peer -> peer.createCategory(category, true));

            doCallbacks(NOTIFY.UPDATE_CATEGORY);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Tạo thể loại mới thành công!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getCategory(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updateCategory(Category category, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String normName = category.getName() != null ? category.getName().replaceAll("\\s+", " ").trim() : "";
            String updateCategoryQuery = "UPDATE category SET name = ? WHERE id = ?";
            try (PreparedStatement updateCategoryStatement = conn.prepareStatement(updateCategoryQuery)) {
                updateCategoryStatement.setString(1, normName);
                updateCategoryStatement.setInt(2, category.getId());
                updateCategoryStatement.executeUpdate();
            }

            deleteLogsForRecord("category", category.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateCategory(category, true));

            doCallbacks(NOTIFY.UPDATE_CATEGORY);
            doCallbacks(NOTIFY.UPDATE_BOOK);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Updated Category successfully!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteCategory(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsAffected;
            try (PreparedStatement deleteCategoryStatement = conn.prepareStatement("DELETE FROM category WHERE id = ?")) {
                deleteCategoryStatement.setInt(1, id);
                rowsAffected = deleteCategoryStatement.executeUpdate();
            }

            deleteLogsForRecord("category", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteCategory(id, true));

            if (rowsAffected > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_CATEGORY);
                doCallbacks(NOTIFY.UPDATE_BOOK);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Deleted category successfully!");
            } else {
                return new Response(100, "Category ID " + id + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Published Operations
    // ========================================================

    @Override
    public synchronized Response createPublished(Published published, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String normName = published.getName() != null ? published.getName().replaceAll("\\s+", " ").trim() : "";
            if (normName.isEmpty()) {
                return new Response(100, "Tên nhà xuất bản không được để trống!");
            }

            String checkQuery = "SELECT id FROM published WHERE LOWER(TRIM(name)) = LOWER(?)";
            try (PreparedStatement checkStm = conn.prepareStatement(checkQuery)) {
                checkStm.setString(1, normName);
                try (ResultSet checkRs = checkStm.executeQuery()) {
                    if (checkRs.next()) {
                        int existingId = checkRs.getInt("id");
                        return new Response(200, "NXB '" + normName + "' đã có sẵn trong CSDL (ID: " + existingId + ")");
                    }
                }
            }

            if (isCallFromSever && published.getId() > 0) {
                String query = "INSERT INTO published (id, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)";
                try (PreparedStatement localPst = conn.prepareStatement(query)) {
                    localPst.setInt(1, published.getId());
                    localPst.setString(2, normName);
                    localPst.executeUpdate();
                }
            } else {
                String query = "INSERT INTO published (name) VALUES (?)";
                try (PreparedStatement localPst = conn.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)) {
                    localPst.setString(1, normName);
                    localPst.executeUpdate();
                    try (ResultSet keys = localPst.getGeneratedKeys()) {
                        if (keys.next()) {
                            published.setId(keys.getInt(1));
                        }
                    }
                }
            }

            published.setName(normName);
            syncToPeer(isCallFromSever, peer -> peer.createPublished(published, true));

            doCallbacks(NOTIFY.UPDATE_PUBLISHED);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Tạo nhà xuất bản mới thành công!");
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getPublished(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updatePublished(Published published, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String normName = published.getName() != null ? published.getName().replaceAll("\\s+", " ").trim() : "";
            String query = "UPDATE published SET name = ? WHERE id = ?";
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setString(1, normName);
                localPst.setInt(2, published.getId());
                localPst.executeUpdate();
            }

            deleteLogsForRecord("published", published.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updatePublished(published, true));

            doCallbacks(NOTIFY.UPDATE_PUBLISHED);
            doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Updated Publisher successfully!");
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deletePublished(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rows;
            try (PreparedStatement localPst = conn.prepareStatement("DELETE FROM published WHERE id = ?")) {
                localPst.setInt(1, id);
                rows = localPst.executeUpdate();
            }

            deleteLogsForRecord("published", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deletePublished(id, true));

            if (rows > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_PUBLISHED);
                doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Deleted Publisher successfully!");
            } else {
                return new Response(100, "Publisher ID " + id + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Patron Operations
    // ========================================================

    @Override
    public synchronized Response createPatron(Patron patron, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String roleToInsert = (patron.getRole() != null && !patron.getRole().isEmpty()) ? patron.getRole() : "PATRON";
            int rowsInserted;
            if (isCallFromSever && patron.getId() > 0) {
                String query = "INSERT INTO patron_account (id, first_name, last_name, email, password, status, role) VALUES (?, ?, ?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE first_name=VALUES(first_name), last_name=VALUES(last_name), email=VALUES(email), password=VALUES(password), status=VALUES(status), role=VALUES(role)";
                try (PreparedStatement localPst = conn.prepareStatement(query)) {
                    localPst.setInt(1, patron.getId());
                    localPst.setString(2, patron.getFirstName());
                    localPst.setString(3, patron.getLastName());
                    localPst.setString(4, patron.getEmail());
                    localPst.setString(5, patron.getPassword());
                    localPst.setBoolean(6, patron.isStatus());
                    localPst.setString(7, roleToInsert);
                    rowsInserted = localPst.executeUpdate();
                }
            } else {
                String query = "INSERT INTO patron_account (first_name, last_name, email, password, status, role) VALUES (?, ?, ?, ?, ?, ?)";
                try (PreparedStatement localPst = conn.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)) {
                    localPst.setString(1, patron.getFirstName());
                    localPst.setString(2, patron.getLastName());
                    localPst.setString(3, patron.getEmail());
                    localPst.setString(4, patron.getPassword());
                    localPst.setBoolean(5, patron.isStatus());
                    localPst.setString(6, roleToInsert);
                    rowsInserted = localPst.executeUpdate();
                    try (ResultSet keys = localPst.getGeneratedKeys()) {
                        if (keys.next()) {
                            patron.setId(keys.getInt(1));
                        }
                    }
                }
            }

            if (rowsInserted > 0) {
                syncToPeer(isCallFromSever, peer -> peer.createPatron(patron, true));
                doCallbacks(NOTIFY.UPDATE_PATRON);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Create new patron account successfully");
            } else {
                return new Response(100, "Failed to create new patron account.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getPatron(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updatePatron(Patron patron, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String roleToUpdate = (patron.getRole() != null && !patron.getRole().isEmpty()) ? patron.getRole() : "PATRON";
            boolean hasPassword = patron.getPassword() != null && !patron.getPassword().trim().isEmpty();
            String query = hasPassword
                    ? "UPDATE patron_account SET first_name = ?, last_name = ?, email = ?, password = ?, status = ?, role = ? WHERE id = ?"
                    : "UPDATE patron_account SET first_name = ?, last_name = ?, email = ?, status = ?, role = ? WHERE id = ?";

            int rowsUpdated;
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setString(1, patron.getFirstName());
                localPst.setString(2, patron.getLastName());
                localPst.setString(3, patron.getEmail());
                if (hasPassword) {
                    localPst.setString(4, patron.getPassword());
                    localPst.setBoolean(5, patron.isStatus());
                    localPst.setString(6, roleToUpdate);
                    localPst.setInt(7, patron.getId());
                } else {
                    localPst.setBoolean(4, patron.isStatus());
                    localPst.setString(5, roleToUpdate);
                    localPst.setInt(6, patron.getId());
                }
                rowsUpdated = localPst.executeUpdate();
            }

            deleteLogsForRecord("patron_account", patron.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updatePatron(patron, true));

            if (rowsUpdated > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_PATRON);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Cập nhật thông tin & quyền hạn thành công!");
            } else {
                return new Response(100, "Không tìm thấy độc giả có ID " + patron.getId());
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deletePatron(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsDeleted;
            try (PreparedStatement localPst = conn.prepareStatement("DELETE FROM patron_account WHERE id = ?")) {
                localPst.setInt(1, id);
                rowsDeleted = localPst.executeUpdate();
            }

            deleteLogsForRecord("patron_account", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deletePatron(id, true));

            if (rowsDeleted > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_PATRON);
                doCallbacks(NOTIFY.UPDATE_CHECKOUT);
                doCallbacks(NOTIFY.UPDATE_HOLD);
                doCallbacks(NOTIFY.UPDATE_NOTIFICATION);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Successfully deleted patron.");
            } else {
                return new Response(100, "No patron found with ID " + id);
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD BookCopy Operations
    // ========================================================

    @Override
    public synchronized Response createBookCopy(BookCopy bookCopy, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            if (isCallFromSever && bookCopy.getId() > 0) {
                String query = "INSERT INTO book_copy (id, year_published, book_id, published_id) VALUES (?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE year_published=VALUES(year_published), book_id=VALUES(book_id), published_id=VALUES(published_id)";
                try (PreparedStatement localPst = conn.prepareStatement(query)) {
                    localPst.setInt(1, bookCopy.getId());
                    localPst.setInt(2, bookCopy.getYear_published());
                    localPst.setInt(3, bookCopy.getBook_id());
                    localPst.setInt(4, bookCopy.getPublished_id());
                    localPst.executeUpdate();
                }
            } else {
                String query = "INSERT INTO book_copy (year_published, book_id, published_id) VALUES (?, ?, ?)";
                try (PreparedStatement localPst = conn.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)) {
                    localPst.setInt(1, bookCopy.getYear_published());
                    localPst.setInt(2, bookCopy.getBook_id());
                    localPst.setInt(3, bookCopy.getPublished_id());
                    localPst.executeUpdate();
                    try (ResultSet keys = localPst.getGeneratedKeys()) {
                        if (keys.next()) {
                            bookCopy.setId(keys.getInt(1));
                        }
                    }
                }
            }

            syncToPeer(isCallFromSever, peer -> peer.createBookCopy(bookCopy, true));

            doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Create book copy successfully");
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getBookCopy(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updateBookCopy(BookCopy bookCopy, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String query = "UPDATE book_copy SET year_published = ?, book_id = ?, published_id = ? WHERE id = ?";
            int rowsUpdated;
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setInt(1, bookCopy.getYear_published());
                localPst.setInt(2, bookCopy.getBook_id());
                localPst.setInt(3, bookCopy.getPublished_id());
                localPst.setInt(4, bookCopy.getId());
                rowsUpdated = localPst.executeUpdate();
            }

            deleteLogsForRecord("book_copy", bookCopy.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateBookCopy(bookCopy, true));

            if (rowsUpdated > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Updated book copy successfully!");
            } else {
                return new Response(100, "Book copy ID " + bookCopy.getId() + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteBookCopy(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsDeleted;
            try (PreparedStatement localPst = conn.prepareStatement("DELETE FROM book_copy WHERE id = ?")) {
                localPst.setInt(1, id);
                rowsDeleted = localPst.executeUpdate();
            }

            deleteLogsForRecord("book_copy", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteBookCopy(id, true));

            if (rowsDeleted > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Deleted book copy successfully!");
            } else {
                return new Response(100, "Book copy ID " + id + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Hold Operations
    // ========================================================

    @Override
    public synchronized Response createHold(Hold hold, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            if (isCallFromSever && hold.getId() > 0) {
                String query = "INSERT INTO hold (id, start_time, end_time, patron_id, book_copy_id) VALUES (?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE start_time=VALUES(start_time), end_time=VALUES(end_time), patron_id=VALUES(patron_id), book_copy_id=VALUES(book_copy_id)";
                try (PreparedStatement localPst = conn.prepareStatement(query)) {
                    localPst.setInt(1, hold.getId());
                    localPst.setTimestamp(2, hold.getStart_time());
                    localPst.setTimestamp(3, hold.getEnd_time());
                    localPst.setInt(4, hold.getPatron_id());
                    localPst.setInt(5, hold.getBook_copy_id());
                    localPst.executeUpdate();
                }
            } else {
                String query = "INSERT INTO hold (start_time, end_time, patron_id, book_copy_id) VALUES (?, ?, ?, ?)";
                try (PreparedStatement localPst = conn.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)) {
                    localPst.setTimestamp(1, hold.getStart_time());
                    localPst.setTimestamp(2, hold.getEnd_time());
                    localPst.setInt(3, hold.getPatron_id());
                    localPst.setInt(4, hold.getBook_copy_id());
                    localPst.executeUpdate();
                    try (ResultSet keys = localPst.getGeneratedKeys()) {
                        if (keys.next()) {
                            hold.setId(keys.getInt(1));
                        }
                    }
                }
            }

            syncToPeer(isCallFromSever, peer -> peer.createHold(hold, true));

            doCallbacks(NOTIFY.UPDATE_HOLD);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Create hold successfully");
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getHold(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updateHold(Hold hold, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String query = "UPDATE hold SET start_time = ?, end_time = ?, patron_id = ?, book_copy_id = ? WHERE id = ?";
            int rowsUpdated;
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setTimestamp(1, hold.getStart_time());
                localPst.setTimestamp(2, hold.getEnd_time());
                localPst.setInt(3, hold.getPatron_id());
                localPst.setInt(4, hold.getBook_copy_id());
                localPst.setInt(5, hold.getId());
                rowsUpdated = localPst.executeUpdate();
            }

            deleteLogsForRecord("hold", hold.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateHold(hold, true));

            if (rowsUpdated > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_HOLD);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Hold updated successfully.");
            } else {
                return new Response(100, "No hold found with ID " + hold.getId());
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteHold(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsDeleted;
            try (PreparedStatement localPst = conn.prepareStatement("DELETE FROM hold WHERE id = ?")) {
                localPst.setInt(1, id);
                rowsDeleted = localPst.executeUpdate();
            }

            deleteLogsForRecord("hold", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteHold(id, true));

            if (rowsDeleted > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_HOLD);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Hold deleted successfully.");
            } else {
                return new Response(100, "No hold found with ID " + id);
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Checkout Operations
    // ========================================================

    @Override
    public synchronized Response createCheckout(Checkout checkout, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();

            if (!isCallFromSever) {
                String checkQuery = "SELECT id FROM checkout WHERE book_copy_id = ? AND is_returned = 0";
                try (PreparedStatement checkStmt = conn.prepareStatement(checkQuery)) {
                    checkStmt.setInt(1, checkout.getBook_copy_id());
                    try (ResultSet checkRs = checkStmt.executeQuery()) {
                        if (checkRs.next()) {
                            return new Response(100, "Bản sao sách này hiện đang được độc giả khác mượn!");
                        }
                    }
                }
            }

            if (isCallFromSever && checkout.getId() > 0) {
                String query = "INSERT INTO checkout (id, start_time, end_time, is_returned, patron_id, book_copy_id) VALUES (?, ?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE start_time=VALUES(start_time), end_time=VALUES(end_time), is_returned=VALUES(is_returned), patron_id=VALUES(patron_id), book_copy_id=VALUES(book_copy_id)";
                try (PreparedStatement localPst = conn.prepareStatement(query)) {
                    localPst.setInt(1, checkout.getId());
                    localPst.setTimestamp(2, checkout.getStart_time());
                    localPst.setTimestamp(3, checkout.getEnd_time());
                    localPst.setBoolean(4, checkout.isIs_returned());
                    localPst.setInt(5, checkout.getPatron_id());
                    localPst.setInt(6, checkout.getBook_copy_id());
                    localPst.executeUpdate();
                }
            } else {
                String query = "INSERT INTO checkout (start_time, end_time, is_returned, patron_id, book_copy_id) VALUES (?, ?, ?, ?, ?)";
                try (PreparedStatement localPst = conn.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)) {
                    localPst.setTimestamp(1, checkout.getStart_time());
                    localPst.setTimestamp(2, checkout.getEnd_time());
                    localPst.setBoolean(3, checkout.isIs_returned());
                    localPst.setInt(4, checkout.getPatron_id());
                    localPst.setInt(5, checkout.getBook_copy_id());
                    localPst.executeUpdate();
                    try (ResultSet keys = localPst.getGeneratedKeys()) {
                        if (keys.next()) {
                            checkout.setId(keys.getInt(1));
                        }
                    }
                }
            }

            syncToPeer(isCallFromSever, peer -> peer.createCheckout(checkout, true));

            doCallbacks(NOTIFY.CLIENT_UPDATE_CHECKOUT);
            doCallbacks(NOTIFY.UPDATE_CHECKOUT);
            doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
            doCallbacks(NOTIFY.UPDATE_BOOK);
            doCallbacks(NOTIFY.UPDATE_HISTORY);

            return new Response(200, "Tạo phiếu mượn sách thành công!");
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public Response getCheckout(int id) throws RemoteException {
        return null;
    }

    @Override
    public synchronized Response updateCheckout(Checkout checkout, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String query = "UPDATE checkout SET start_time = ?, end_time = ?, is_returned = ?, patron_id = ?, book_copy_id = ? WHERE id = ?";
            int rowsUpdated;
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setTimestamp(1, checkout.getStart_time());
                localPst.setTimestamp(2, checkout.getEnd_time());
                localPst.setBoolean(3, checkout.isIs_returned());
                localPst.setInt(4, checkout.getPatron_id());
                localPst.setInt(5, checkout.getBook_copy_id());
                localPst.setInt(6, checkout.getId());
                rowsUpdated = localPst.executeUpdate();
            }

            deleteLogsForRecord("checkout", checkout.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateCheckout(checkout, true));

            if (rowsUpdated > 0 || isCallFromSever) {
                if (!isCallFromSever && checkout.isIs_returned()) {
                    Notification notification = new Notification();
                    notification.setMessage("ID " + checkout.getId() + ": Thủ thư đã duyệt/hoàn tất mượn sách!");
                    notification.setPatron_id(checkout.getPatron_id());
                    notification.setSend_at(new Timestamp(new Date().getTime()));
                    createNotification(notification, false);
                }
                doCallbacks(NOTIFY.CLIENT_UPDATE_CHECKOUT);
                doCallbacks(NOTIFY.UPDATE_CHECKOUT);
                doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
                doCallbacks(NOTIFY.UPDATE_BOOK);
                doCallbacks(NOTIFY.UPDATE_HISTORY);

                return new Response(200, "Cập nhật phiếu mượn thành công.");
            } else {
                return new Response(100, "Không tìm thấy phiếu mượn ID " + checkout.getId());
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteCheckout(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsDeleted;
            try (PreparedStatement localPst = conn.prepareStatement("DELETE FROM checkout WHERE id = ?")) {
                localPst.setInt(1, id);
                rowsDeleted = localPst.executeUpdate();
            }

            deleteLogsForRecord("checkout", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteCheckout(id, true));

            if (rowsDeleted > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.CLIENT_UPDATE_CHECKOUT);
                doCallbacks(NOTIFY.UPDATE_CHECKOUT);
                doCallbacks(NOTIFY.UPDATE_BOOK_COPY);
                doCallbacks(NOTIFY.UPDATE_BOOK);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Trả sách / Xóa phiếu mượn thành công.");
            } else {
                return new Response(100, "Không tìm thấy phiếu mượn ID " + id);
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Notification Operations
    // ========================================================

    @Override
    public synchronized Response createNotification(Notification notification, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            if (isCallFromSever && notification.getId() > 0) {
                String insertNotifQuery = "INSERT INTO notification (id, sent_at, message, patron_id) VALUES (?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE sent_at=VALUES(sent_at), message=VALUES(message), patron_id=VALUES(patron_id)";
                try (PreparedStatement notifStmt = conn.prepareStatement(insertNotifQuery)) {
                    notifStmt.setInt(1, notification.getId());
                    notifStmt.setTimestamp(2, notification.getSend_at());
                    notifStmt.setString(3, notification.getMessage());
                    notifStmt.setInt(4, notification.getPatron_id());
                    notifStmt.executeUpdate();
                }
            } else {
                String insertNotifQuery = "INSERT INTO notification (sent_at, message, patron_id) VALUES (?, ?, ?)";
                try (PreparedStatement notifStmt = conn.prepareStatement(insertNotifQuery, Statement.RETURN_GENERATED_KEYS)) {
                    notifStmt.setTimestamp(1, notification.getSend_at());
                    notifStmt.setString(2, notification.getMessage());
                    notifStmt.setInt(3, notification.getPatron_id());
                    notifStmt.executeUpdate();
                    try (ResultSet keys = notifStmt.getGeneratedKeys()) {
                        if (keys.next()) {
                            notification.setId(keys.getInt(1));
                        }
                    }
                }
            }

            syncToPeer(isCallFromSever, peer -> peer.createNotification(notification, true));

            doCallbacks(NOTIFY.UPDATE_NOTIFICATION);
            doCallbacks(NOTIFY.CLIENT_UPDATE_NOTIFICATION);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Created new notification successfully!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response getNotification(int patron_id) throws RemoteException {
        Vector<String> localTitle = new Vector<>();
        Vector<Vector<Object>> localData = new Vector<>();
        String query = "SELECT sent_at, message FROM notification WHERE patron_id = ? ORDER BY id DESC";
        try {
            checkConnection();
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setInt(1, patron_id);
                try (ResultSet localRst = localPst.executeQuery()) {
                    Collections.addAll(localTitle, "Time", "Message");
                    while (localRst.next()) {
                        Vector<Object> row = new Vector<>();
                        row.add(localRst.getTimestamp("sent_at"));
                        row.add(localRst.getString("message"));
                        localData.add(row);
                    }
                }
            }
            return new Response(200, new DefaultTableModel(localData, localTitle));
        } catch (SQLException e) {
            System.err.println("Error in getNotification: " + e);
            return new Response(100, null);
        }
    }

    @Override
    public synchronized Response updateNotification(Notification notification, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String updateNotifQuery = "UPDATE notification SET sent_at = ?, message = ?, patron_id = ? WHERE id = ?";
            try (PreparedStatement notifStmt = conn.prepareStatement(updateNotifQuery)) {
                notifStmt.setTimestamp(1, notification.getSend_at());
                notifStmt.setString(2, notification.getMessage());
                notifStmt.setInt(3, notification.getPatron_id());
                notifStmt.setInt(4, notification.getId());
                notifStmt.executeUpdate();
            }

            deleteLogsForRecord("notification", notification.getId(), true);
            syncToPeer(isCallFromSever, peer -> peer.updateNotification(notification, true));

            doCallbacks(NOTIFY.UPDATE_NOTIFICATION);
            doCallbacks(NOTIFY.CLIENT_UPDATE_NOTIFICATION);
            doCallbacks(NOTIFY.UPDATE_HISTORY);
            return new Response(200, "Updated notification successfully!");
        } catch (Exception e) {
            return new Response(100, e.getMessage());
        }
    }

    @Override
    public synchronized Response deleteNotification(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int rowsAffected;
            try (PreparedStatement notifStmt = conn.prepareStatement("DELETE FROM notification WHERE id = ?")) {
                notifStmt.setInt(1, id);
                rowsAffected = notifStmt.executeUpdate();
            }

            deleteLogsForRecord("notification", id, true);
            syncToPeer(isCallFromSever, peer -> peer.deleteNotification(id, true));

            if (rowsAffected > 0 || isCallFromSever) {
                doCallbacks(NOTIFY.UPDATE_NOTIFICATION);
                doCallbacks(NOTIFY.CLIENT_UPDATE_NOTIFICATION);
                doCallbacks(NOTIFY.UPDATE_HISTORY);
                return new Response(200, "Deleted notification successfully!");
            } else {
                return new Response(100, "Notification ID " + id + " not found.");
            }
        } catch (SQLException e) {
            return new Response(100, e.getMessage());
        }
    }

    // ========================================================
    // CRUD Log Operations (Distributed Record Locking)
    // ========================================================

    @Override
    public synchronized int createLog(Log log, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            // Avoid duplicate lock rows from the same owner on the same record
            String dedupQuery = "SELECT id FROM log WHERE table_name = ? AND col_id = ? AND ip = ? AND username = ?";
            try (PreparedStatement dedupStm = conn.prepareStatement(dedupQuery)) {
                dedupStm.setString(1, log.getTable_name());
                dedupStm.setInt(2, log.getCol_id());
                dedupStm.setString(3, log.getIp());
                dedupStm.setString(4, log.getUsername());
                try (ResultSet rs = dedupStm.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt("id");
                    }
                }
            }

            String createLogQuery = "INSERT INTO log (ip, username, table_name, col_id, time_start) VALUES (?, ?, ?, ?, ?)";
            int generatedId = -1;
            try (PreparedStatement createLogStatement = conn.prepareStatement(createLogQuery, Statement.RETURN_GENERATED_KEYS)) {
                createLogStatement.setString(1, log.getIp());
                createLogStatement.setString(2, log.getUsername());
                createLogStatement.setString(3, log.getTable_name());
                createLogStatement.setInt(4, log.getCol_id());
                createLogStatement.setTimestamp(5, log.getTime_start() != null ? log.getTime_start() : new Timestamp(System.currentTimeMillis()));
                createLogStatement.executeUpdate();
                try (ResultSet generatedKeys = createLogStatement.getGeneratedKeys()) {
                    if (generatedKeys.next()) {
                        generatedId = generatedKeys.getInt(1);
                    }
                }
            }

            syncToPeer(isCallFromSever, peer -> peer.createLog(log, true));
            return generatedId;
        } catch (Exception e) {
            System.err.println("Error in createLog: " + e.getMessage());
            return -1;
        }
    }

    @Override
    public synchronized void updateLog(Log log, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String oldTable = null;
            int oldColId = -1;
            try (PreparedStatement findStm = conn.prepareStatement("SELECT table_name, col_id FROM log WHERE id = ?")) {
                findStm.setInt(1, log.getId());
                try (ResultSet rs = findStm.executeQuery()) {
                    if (rs.next()) {
                        oldTable = rs.getString("table_name");
                        oldColId = rs.getInt("col_id");
                    }
                }
            }

            String updateLogQuery = "UPDATE log SET ip = ?, username = ?, table_name = ?, col_id = ?, time_start = ? WHERE id = ?";
            try (PreparedStatement updateLogStatement = conn.prepareStatement(updateLogQuery)) {
                updateLogStatement.setString(1, log.getIp());
                updateLogStatement.setString(2, log.getUsername());
                updateLogStatement.setString(3, log.getTable_name());
                updateLogStatement.setInt(4, log.getCol_id());
                updateLogStatement.setTimestamp(5, log.getTime_start());
                updateLogStatement.setInt(6, log.getId());
                updateLogStatement.executeUpdate();
            }

            final String fOldTable = oldTable != null ? oldTable : log.getTable_name();
            final int fOldColId = oldColId;
            syncToPeer(isCallFromSever, peer -> peer.updateLogByTarget(fOldTable, fOldColId, log, true));
        } catch (Exception e) {
            System.err.println("Error in updateLog: " + e.getMessage());
        }
    }

    @Override
    public synchronized void updateLogByTarget(String table_name, int oldColId, Log newLog, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            int affected = 0;
            if (oldColId >= 0) {
                String query = "UPDATE log SET col_id = ?, time_start = ? WHERE table_name = ? AND col_id = ? AND ip = ? AND username = ?";
                try (PreparedStatement stm = conn.prepareStatement(query)) {
                    stm.setInt(1, newLog.getCol_id());
                    stm.setTimestamp(2, newLog.getTime_start() != null ? newLog.getTime_start() : new Timestamp(System.currentTimeMillis()));
                    stm.setString(3, table_name);
                    stm.setInt(4, oldColId);
                    stm.setString(5, newLog.getIp());
                    stm.setString(6, newLog.getUsername());
                    affected = stm.executeUpdate();
                }
            }
            if (affected == 0) {
                // Fallback: remove any stale lock for this owner & insert fresh
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM log WHERE ip = ? AND username = ?")) {
                    del.setString(1, newLog.getIp());
                    del.setString(2, newLog.getUsername());
                    del.executeUpdate();
                }
                createLog(newLog, true);
            }
            syncToPeer(isCallFromSever, peer -> peer.updateLogByTarget(table_name, oldColId, newLog, true));
        } catch (SQLException e) {
            System.err.println("Error in updateLogByTarget: " + e.getMessage());
        }
    }

    @Override
    public synchronized void deleteLog(int id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String tableName = null;
            int colId = -1;
            String ip = null;
            String username = null;

            try (PreparedStatement findStm = conn.prepareStatement("SELECT table_name, col_id, ip, username FROM log WHERE id = ?")) {
                findStm.setInt(1, id);
                try (ResultSet rs = findStm.executeQuery()) {
                    if (rs.next()) {
                        tableName = rs.getString("table_name");
                        colId = rs.getInt("col_id");
                        ip = rs.getString("ip");
                        username = rs.getString("username");
                    }
                }
            }

            try (PreparedStatement deleteLogStatement = conn.prepareStatement("DELETE FROM log WHERE id = ?")) {
                deleteLogStatement.setInt(1, id);
                deleteLogStatement.executeUpdate();
            }

            if (tableName != null) {
                final String fTable = tableName;
                final int fColId = colId;
                final String fIp = ip;
                final String fUser = username;
                syncToPeer(isCallFromSever, peer -> peer.deleteLogByTarget(fTable, fColId, fIp, fUser, true));
            }
        } catch (SQLException e) {
            System.err.println("Error in deleteLog: " + e.getMessage());
        }
    }

    @Override
    public synchronized void deleteLogByTarget(String table_name, int col_id, String ip, String username, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            String query = "DELETE FROM log WHERE table_name = ? AND col_id = ? AND ip = ? AND username = ?";
            try (PreparedStatement stm = conn.prepareStatement(query)) {
                stm.setString(1, table_name);
                stm.setInt(2, col_id);
                stm.setString(3, ip);
                stm.setString(4, username);
                stm.executeUpdate();
            }
            syncToPeer(isCallFromSever, peer -> peer.deleteLogByTarget(table_name, col_id, ip, username, true));
        } catch (SQLException e) {
            System.err.println("Error in deleteLogByTarget: " + e.getMessage());
        }
    }

    @Override
    public synchronized void deleteLogsForRecord(String table_name, int col_id, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            try (PreparedStatement stm = conn.prepareStatement("DELETE FROM log WHERE table_name = ? AND col_id = ?")) {
                stm.setString(1, table_name);
                stm.setInt(2, col_id);
                stm.executeUpdate();
            }
            syncToPeer(isCallFromSever, peer -> peer.deleteLogsForRecord(table_name, col_id, true));
        } catch (SQLException e) {
            System.err.println("Error in deleteLogsForRecord: " + e.getMessage());
        }
    }

    @Override
    public synchronized void deleteLogsByOwner(String ip, String username, boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            try (PreparedStatement stm = conn.prepareStatement("DELETE FROM log WHERE ip = ? AND username = ?")) {
                stm.setString(1, ip);
                stm.setString(2, username);
                stm.executeUpdate();
            }
            syncToPeer(isCallFromSever, peer -> peer.deleteLogsByOwner(ip, username, true));
        } catch (SQLException e) {
            System.err.println("Error in deleteLogsByOwner: " + e.getMessage());
        }
    }

    @Override
    public synchronized void deleteAllLog(boolean isCallFromSever) throws RemoteException {
        try {
            checkConnection();
            try (PreparedStatement deleteLogStatement = conn.prepareStatement("DELETE FROM log")) {
                deleteLogStatement.executeUpdate();
            }
            syncToPeer(isCallFromSever, peer -> peer.deleteAllLog(true));
        } catch (SQLException e) {
            System.err.println("Error in deleteAllLog: " + e.getMessage());
        }
    }

    @Override
    public synchronized boolean checkLog(String table_name, int col_id) throws RemoteException {
        try {
            checkConnection();
            String checkLogQuery = "SELECT COUNT(*) FROM log WHERE table_name = ? AND col_id = ?";
            try (PreparedStatement checkLogStatement = conn.prepareStatement(checkLogQuery)) {
                checkLogStatement.setString(1, table_name);
                checkLogStatement.setInt(2, col_id);
                try (ResultSet resultSet = checkLogStatement.executeQuery()) {
                    if (resultSet.next()) {
                        return resultSet.getInt(1) > 0;
                    }
                }
            }
            return false;
        } catch (SQLException e) {
            System.err.println("Error in checkLog: " + e.getMessage());
            return false;
        }
    }

    @Override
    public synchronized boolean checkLogForOwner(String table_name, int col_id, String ip, String username) throws RemoteException {
        try {
            checkConnection();
            String query = "SELECT COUNT(*) FROM log WHERE table_name = ? AND col_id = ? AND NOT (ip = ? AND username = ?)";
            try (PreparedStatement stm = conn.prepareStatement(query)) {
                stm.setString(1, table_name);
                stm.setInt(2, col_id);
                stm.setString(3, ip);
                stm.setString(4, username);
                try (ResultSet rs = stm.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1) > 0;
                    }
                }
            }
            return false;
        } catch (SQLException e) {
            System.err.println("Error in checkLogForOwner: " + e.getMessage());
            return false;
        }
    }

    // ========================================================
    // Authentication & Registration
    // ========================================================

    @Override
    public synchronized Response loginClient(Patron patron) throws RemoteException {
        String email = patron.getEmail();
        String password = patron.getPassword();

        try {
            checkConnection();
            String query = "SELECT * FROM patron_account WHERE email = ?";
            try (PreparedStatement localPst = conn.prepareStatement(query)) {
                localPst.setString(1, email);
                try (ResultSet localRst = localPst.executeQuery()) {
                    if (localRst.next()) {
                        String password_db = localRst.getString("password");
                        boolean passwordMatch = password_db.equals(password);

                        if (passwordMatch) {
                            if (!localRst.getBoolean("status")) {
                                return new Response(100, "Account has been suspended! Please contact Library Management.");
                            }
                            patron.setId(localRst.getInt("id"));
                            patron.setFirstName(localRst.getString("first_name"));
                            patron.setLastName(localRst.getString("last_name"));
                            patron.setStatus(localRst.getBoolean("status"));
                            patron.setRole(localRst.getString("role"));
                            return new Response(200, patron);
                        } else {
                            return new Response(100, "Invalid email or password!");
                        }
                    } else {
                        return new Response(100, "User account not found!");
                    }
                }
            }
        } catch (SQLException e) {
            return new Response(100, "Database error: " + e.getMessage());
        }
    }

    @Override
    public synchronized Response registerClient(Patron patron) throws RemoteException {
        if (patron.getRole() == null || patron.getRole().trim().isEmpty()) {
            patron.setRole("PATRON");
        }
        patron.setStatus(true);
        Response res = createPatron(patron, false);
        if (res.getStatus() == 200) {
            return new Response(200, "Registration successful!");
        }
        return res;
    }
}
