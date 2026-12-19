package server.db;

import common.rmi.*;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DBConnection {

    public Connection getConnect() {
        String dbUrl = "jdbc:mysql://" + Config.IP_DB + ":" + Config.PORT_DB + "/" + Config.NAME_DB
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Ho_Chi_Minh&useUnicode=true&characterEncoding=UTF-8&characterSetResults=UTF-8";
        Connection connection = null;
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            connection = DriverManager.getConnection(dbUrl, Config.USER_DB, Config.PASSWORD_DB);
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("SET NAMES utf8mb4");
                stmt.execute("SET CHARACTER SET utf8mb4");
            } catch (Exception ignored) {}
            System.out.println(">> Database connect successfully to " + Config.IP_DB + ":" + Config.PORT_DB + "/" + Config.NAME_DB + "!");
        } catch (ClassNotFoundException e) {
            System.err.println(">> MySQL JDBC Driver not found!");
            e.printStackTrace();
        } catch (SQLException e) {
            System.err.println(">> Connect failure to database: " + e.getMessage());
            e.printStackTrace();
        }
        return connection;
    }
}
