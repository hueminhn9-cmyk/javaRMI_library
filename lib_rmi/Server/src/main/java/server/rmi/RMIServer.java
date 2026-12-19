package server.rmi;

import common.rmi.*;

import java.net.MalformedURLException;
import java.net.UnknownHostException;
import java.rmi.Naming;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.sql.SQLException;

public class RMIServer {
    public static void main(String[] args) {
        try {
            Config.applyArgs(args);

            System.setProperty("java.rmi.server.hostname", Config.IP_SERVER);
            LibraryImpl server = new LibraryImpl();
            LocateRegistry.createRegistry(Config.PORT_SERVER);

            String localUrl = "rmi://" + Config.IP_SERVER + ":" + Config.PORT_SERVER + "/api";
            Naming.rebind(localUrl, server);

            System.out.println(">>>>> INFO: RMI Server started!");
            System.out.println("      Local RMI URL : " + localUrl);
            if (Config.IP_SERVER_2 != null && !Config.IP_SERVER_2.trim().isEmpty()) {
                System.out.println("      Peer RMI URL  : rmi://" + Config.IP_SERVER_2 + ":" + Config.PORT_SERVER_2 + "/api");
            } else {
                System.out.println("      Peer RMI URL  : (disabled - standalone mode)");
            }
        } catch (RemoteException e) {
            e.printStackTrace();
        } catch (UnknownHostException e) {
            throw new RuntimeException(e);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } catch (MalformedURLException e) {
            throw new RuntimeException(e);
        }
    }
}
