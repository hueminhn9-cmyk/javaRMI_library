package common.rmi;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class Config {

    public static String IP_SERVER = "localhost";
    public static Integer PORT_SERVER = 1235;

    public static String IP_SERVER_2 = "";
    public static Integer PORT_SERVER_2 = 1234;

    public static String IP_CLIENT = "";

    public static String IP_DB = "localhost";
    public static Integer PORT_DB = 3306;
    public static String NAME_DB = "lib_rmi_db";
    public static String USER_DB = "root";
    public static String PASSWORD_DB = "";

    public static Integer DAY_FOR_BORROW = 7;

    static {
        loadDefaultConfig();
    }

    /**
     * Load optional configuration overrides from config.properties if available.
     */
    public static void loadDefaultConfig() {
        String customPath = System.getProperty("lib.config");
        String[] candidatePaths = customPath != null
                ? new String[]{customPath}
                : new String[]{"config.properties", "Server/config.properties", "Client/config.properties"};

        for (String path : candidatePaths) {
            File file = new File(path);
            if (file.isFile()) {
                try (InputStream in = new FileInputStream(file)) {
                    Properties props = new Properties();
                    props.load(in);
                    applyProperties(props);
                    System.out.println(">> Loaded configuration from: " + file.getAbsolutePath());
                    break;
                } catch (IOException e) {
                    System.err.println(">> Failed to load config file " + path + ": " + e.getMessage());
                }
            }
        }
    }

    /**
     * Apply CLI arguments in key=value or --key=value format (e.g. --ip=192.168.1.10 --port=1235).
     */
    public static void applyArgs(String[] args) {
        if (args == null) return;
        Properties props = new Properties();
        for (String arg : args) {
            if (arg == null) continue;
            String cleaned = arg.startsWith("--") ? arg.substring(2) : arg;
            int eq = cleaned.indexOf('=');
            if (eq > 0) {
                String k = cleaned.substring(0, eq).trim();
                String v = cleaned.substring(eq + 1).trim();
                props.setProperty(mapArgKey(k), v);
            }
        }
        applyProperties(props);
    }

    private static String mapArgKey(String key) {
        switch (key.toLowerCase()) {
            case "ip":
            case "ip_server":
                return "IP_SERVER";
            case "port":
            case "port_server":
                return "PORT_SERVER";
            case "ip2":
            case "ip_server_2":
                return "IP_SERVER_2";
            case "port2":
            case "port_server_2":
                return "PORT_SERVER_2";
            case "ip_client":
                return "IP_CLIENT";
            case "ip_db":
                return "IP_DB";
            case "port_db":
                return "PORT_DB";
            case "name_db":
                return "NAME_DB";
            case "user_db":
                return "USER_DB";
            case "password_db":
                return "PASSWORD_DB";
            default:
                return key;
        }
    }

    private static void applyProperties(Properties props) {
        if (props.containsKey("IP_SERVER")) IP_SERVER = props.getProperty("IP_SERVER").trim();
        if (props.containsKey("PORT_SERVER")) PORT_SERVER = parseIntOrDefault(props.getProperty("PORT_SERVER"), PORT_SERVER);
        if (props.containsKey("IP_SERVER_2")) IP_SERVER_2 = props.getProperty("IP_SERVER_2").trim();
        if (props.containsKey("PORT_SERVER_2")) PORT_SERVER_2 = parseIntOrDefault(props.getProperty("PORT_SERVER_2"), PORT_SERVER_2);
        if (props.containsKey("IP_CLIENT")) IP_CLIENT = props.getProperty("IP_CLIENT").trim();
        if (props.containsKey("IP_DB")) IP_DB = props.getProperty("IP_DB").trim();
        if (props.containsKey("PORT_DB")) PORT_DB = parseIntOrDefault(props.getProperty("PORT_DB"), PORT_DB);
        if (props.containsKey("NAME_DB")) NAME_DB = props.getProperty("NAME_DB").trim();
        if (props.containsKey("USER_DB")) USER_DB = props.getProperty("USER_DB").trim();
        if (props.containsKey("PASSWORD_DB")) PASSWORD_DB = props.getProperty("PASSWORD_DB");
        if (props.containsKey("DAY_FOR_BORROW")) DAY_FOR_BORROW = parseIntOrDefault(props.getProperty("DAY_FOR_BORROW"), DAY_FOR_BORROW);
    }

    private static int parseIntOrDefault(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }
}
