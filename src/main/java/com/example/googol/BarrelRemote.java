package com.example.googol;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Map;

/** Remote API implemented by each persistent, replicated index Barrel. */
public interface BarrelRemote extends Remote {
    /** Returns the highest globally ordered update sequence durably applied by this replica. */
    long lastSequence() throws RemoteException;
    /** Applies the next ordered update, ignoring duplicates and rejecting sequence gaps. */
    void apply(UpdateEnvelope update) throws RemoteException;
    /** Intersects the posting lists and returns pages containing every supplied term. */
    List<SearchHit> search(List<String> terms) throws RemoteException;
    /** Returns source URLs in this replica that link to the target URL. */
    List<String> backlinks(String url) throws RemoteException;
    /** Returns replica identity, sequence, page count, vocabulary, and posting count. */
    Map<String, Object> stats() throws RemoteException;
}
