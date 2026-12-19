package patron;

import common.model.*;
import common.rmi.*;

import javax.swing.*;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.rmi.Naming;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;

public class ClientController {
    LibraryRemote libraryRemote;
    ClientInterface callbackObj;

    public ClientController() {
        connectToServer(null);
    }

    public ClientController(ClientInterface client) {
        connectToServer(client);
    }

    private void connectToServer(ClientInterface client) {
        try {
            configureClientHostname();
            libraryRemote = (LibraryRemote) Naming
                    .lookup("rmi://" + Config.IP_SERVER + ":" + Config.PORT_SERVER + "/api");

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

    private void configureClientHostname() {
        try {
            if (Config.IP_CLIENT != null && !Config.IP_CLIENT.trim().isEmpty()) {
                System.setProperty("java.rmi.server.hostname", Config.IP_CLIENT.trim());
            } else if (!"localhost".equalsIgnoreCase(Config.IP_SERVER) && !"127.0.0.1".equals(Config.IP_SERVER)) {
                System.setProperty("java.rmi.server.hostname", InetAddress.getLocalHost().getHostAddress());
            }
        } catch (Exception ignored) {
        }
    }

    // Login - Register
    public Response loginClient(Patron patron) throws RemoteException {
        return libraryRemote.loginClient(patron);
    }

    public Response registerClient(Patron patron) throws RemoteException {
        return libraryRemote.registerClient(patron);
    }

    public Response getNotificationByPatronId(int patron_id) throws RemoteException {
        return libraryRemote.getNotification(patron_id);
    }

    public Response getBookForSearchController() throws RemoteException {
        return libraryRemote.getBooksForSearch();
    }

    public Response getCheckoutsClient(int patron_id) throws RemoteException {
        return libraryRemote.getCheckoutsClient(patron_id);
    }

    public Response clientBorrowBookCopy(Checkout checkout) throws RemoteException {
        return libraryRemote.createCheckout(checkout, false);
    }

    public void exit() throws RemoteException {
        if (libraryRemote != null && callbackObj != null) {
            libraryRemote.unregisterForCallback(callbackObj);
        }
    }

    public Response clientReturnBookCopy(int checkout_id) throws RemoteException {
        return libraryRemote.deleteCheckout(checkout_id, false);
    }

    public Response updatePatronAccount(Patron patron) throws RemoteException {
        return libraryRemote.updatePatron(patron, false);
    }
}
