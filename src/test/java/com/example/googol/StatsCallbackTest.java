package com.example.googol;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class StatsCallbackTest {
    private java.nio.file.Path directory;
    private GatewayService gateway;
    private RecordingListener listener;
    @BeforeEach void setUp() throws Exception { directory=TestWorkspace.create();gateway=new GatewayService(directory.toString(),"localhost:65530",60,0); }
    @AfterEach void tearDown() throws Exception {
        if(gateway!=null)gateway.close();
        if(listener!=null)try{UnicastRemoteObject.unexportObject(listener,true);}catch(Exception ignored){}
        TestWorkspace.delete(directory);
    }
    @Test void pushesStatisticsOnlyWhenTheGatewayStateChanges() throws Exception {
        listener=new RecordingListener();gateway.subscribeStats(listener);
        assertEquals(1,listener.calls.getCount()); // Registration itself does not send a periodic snapshot.
        gateway.submitUrl("https://events.test/");
        assertTrue(listener.calls.await(5,TimeUnit.SECONDS));
        assertEquals(1L,listener.snapshot.get().get("queuedUrls"));
    }
    private static final class RecordingListener extends UnicastRemoteObject implements GatewayStatsListener {
        final CountDownLatch calls=new CountDownLatch(1);final java.util.concurrent.atomic.AtomicReference<Map<String,Object>> snapshot=new java.util.concurrent.atomic.AtomicReference<>();
        RecordingListener()throws RemoteException{super(0);}
        @Override public void changed(Map<String,Object> stats){snapshot.set(stats);calls.countDown();}
    }
}
