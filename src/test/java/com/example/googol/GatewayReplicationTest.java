package com.example.googol;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GatewayReplicationTest {
    Path directory;
    @BeforeEach void createWorkspace() throws Exception { directory=TestWorkspace.create(); }
    @AfterEach void removeWorkspace() throws Exception { TestWorkspace.delete(directory); }

    @Test void durableOutboxRepairsReplicaAndSearchFailsOver() throws Exception {
        int port1=freePort(),port2=freePort();
        Registry registry1=LocateRegistry.createRegistry(port1),registry2=LocateRegistry.createRegistry(port2);
        Path barrel1File=directory.resolve("barrel1/index.bin"),barrel2File=directory.resolve("barrel2/index.bin");
        IndexBarrel first=new IndexBarrel("one",barrel1File),second=new IndexBarrel("two",barrel2File);
        registry1.rebind("GoogolBarrel",first);registry2.rebind("GoogolBarrel",second);
        GatewayService gateway=new GatewayService(directory.resolve("gateway").toString(),"localhost:"+port1+",localhost:"+port2,60,0);
        try {
            gateway.submitUrl("https://one.test/");WorkLease one=gateway.leaseUrl("worker-1");
            PageRecord p1=new PageRecord(one.url(),"One","distributed search",Set.of("distributed","search"),Set.of("https://two.test/"));
            gateway.completeUrl(one,p1,Set.of("https://two.test/"));
            assertEquals(1,first.lastSequence(),gateway.stats().toString());assertEquals(1,second.lastSequence(),gateway.stats().toString());

            gateway.submitUrl("https://two.test/");WorkLease two=gateway.leaseUrl("worker-2");
            PageRecord p2=new PageRecord(two.url(),"Two","distributed systems",Set.of("distributed","systems"),Set.of());
            UnicastRemoteObject.unexportObject(first,true);
            gateway.completeUrl(two,p2,Set.of());
            assertEquals(2,second.lastSequence());

            IndexBarrel recovered=new IndexBarrel("one-recovered",barrel1File);registry1.rebind("GoogolBarrel",recovered);
            assertEquals(1,gateway.search("distributed systems").size());
            assertEquals("https://two.test/",gateway.search("distributed").get(0).url());
            assertEquals(2,recovered.lastSequence());

            UnicastRemoteObject.unexportObject(recovered,true);
            assertEquals(2,gateway.search("distributed").size()); // Gateway serves the other active replica.
            assertEquals(java.util.List.of("https://one.test/"),gateway.backlinks("https://two.test/"));
            assertEquals(2L,gateway.stats().get("sequence"));
            gateway.submitUrl("https://retry.test/");WorkLease retryable=gateway.leaseUrl("worker-retry");
            gateway.failUrl(retryable,"temporary test failure");
            assertEquals(1L,gateway.stats().get("queuedUrls"));
            gateway.close();
            gateway=new GatewayService(directory.resolve("gateway").toString(),"localhost:"+port1+",localhost:"+port2,60,0);
            Thread.sleep(2_200);
            WorkLease retried=gateway.leaseUrl("worker-retry-2");
            assertNotNull(retried);assertEquals("https://retry.test/",retried.url());
        } finally {
            gateway.close();
            try{UnicastRemoteObject.unexportObject(first,true);}catch(Exception ignored){}
            try{UnicastRemoteObject.unexportObject(second,true);}catch(Exception ignored){}
            try{UnicastRemoteObject.unexportObject(registry1,true);}catch(Exception ignored){}
            try{UnicastRemoteObject.unexportObject(registry2,true);}catch(Exception ignored){}
        }
    }

    @Test void searchesAreDistributedRoundRobinAcrossHealthyBarrels() throws Exception {
        int port1=freePort(),port2=freePort();
        while(port2==port1)port2=freePort();
        Registry registry1=LocateRegistry.createRegistry(port1),registry2=LocateRegistry.createRegistry(port2);
        IndexBarrel first=new IndexBarrel("one",directory.resolve("round-robin/one.bin"));
        IndexBarrel second=new IndexBarrel("two",directory.resolve("round-robin/two.bin"));
        registry1.rebind("GoogolBarrel",first);registry2.rebind("GoogolBarrel",second);
        String endpoint1="localhost:"+port1,endpoint2="localhost:"+port2;
        GatewayService gateway=new GatewayService(directory.resolve("round-robin/gateway").toString(),endpoint1+","+endpoint2,60,0);
        try {
            gateway.submitUrl("https://round-robin.test/");
            WorkLease lease=gateway.leaseUrl("worker");
            gateway.completeUrl(lease,new PageRecord(lease.url(),"Round robin","distributed systems",
                    Set.of("distributed","systems"),Set.of()),Set.of());

            for(int i=0;i<6;i++)assertEquals(1,gateway.search("distributed systems").size());

            @SuppressWarnings("unchecked")
            java.util.Map<String,Long> counts=(java.util.Map<String,Long>)gateway.stats().get("queriesByBarrel");
            assertEquals(3L,counts.get(endpoint1));
            assertEquals(3L,counts.get(endpoint2));
        } finally {
            gateway.close();
            try{UnicastRemoteObject.unexportObject(first,true);}catch(Exception ignored){}
            try{UnicastRemoteObject.unexportObject(second,true);}catch(Exception ignored){}
            try{UnicastRemoteObject.unexportObject(registry1,true);}catch(Exception ignored){}
            try{UnicastRemoteObject.unexportObject(registry2,true);}catch(Exception ignored){}
        }
    }
    private static int freePort()throws Exception{try(ServerSocket socket=new ServerSocket(0)){return socket.getLocalPort();}}
}
