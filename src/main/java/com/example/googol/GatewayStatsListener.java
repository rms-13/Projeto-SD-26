package com.example.googol;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.Map;

/** RMI callback invoked when a subscribed system statistic changes. */
public interface GatewayStatsListener extends Remote {
    void changed(Map<String, Object> snapshot) throws RemoteException;
}
