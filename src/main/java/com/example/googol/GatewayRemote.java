package com.example.googol;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Remote API used by Googol clients and parallel Downloaders. */
public interface GatewayRemote extends Remote {
    /** Adds a valid HTTP or HTTPS URL to the durable crawl queue. */
    void submitUrl(String url) throws RemoteException;
    /** Claims one eligible URL using an exclusive, expiring lease; returns null when the queue is empty. */
    WorkLease leaseUrl(String downloaderId) throws RemoteException;
    /** Commits a page and its discovered links; duplicate completion retries are idempotent. */
    void completeUrl(WorkLease lease, PageRecord page, Set<String> discoveredLinks) throws RemoteException;
    /** Releases a failed lease and schedules the URL for a later retry. */
    void failUrl(WorkLease lease, String reason) throws RemoteException;
    /** Registers a Downloader for the live system status. */
    void registerDownloader(String downloaderId) throws RemoteException;
    /** Refreshes a Downloader heartbeat. */
    void heartbeatDownloader(String downloaderId) throws RemoteException;
    /** Removes a Downloader from the live system status. */
    void unregisterDownloader(String downloaderId) throws RemoteException;
    /** Returns pages containing every query term, ranked by known incoming links. */
    List<SearchHit> search(String query) throws RemoteException;
    /** Returns indexed source URLs that link to the normalized target URL. */
    List<String> backlinks(String url) throws RemoteException;
    /** Returns query, replica, queue, Downloader, and latency statistics. */
    Map<String, Object> stats() throws RemoteException;
    /** Subscribes an RMI callback for changes to system statistics. */
    void subscribeStats(GatewayStatsListener listener) throws RemoteException;
    /** Removes a previously registered statistics callback. */
    void unsubscribeStats(GatewayStatsListener listener) throws RemoteException;
}
