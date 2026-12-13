package com.example.googol;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.nio.file.Path;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class IndexBarrelTest {
    Path directory;
    @BeforeEach void createWorkspace() throws Exception { directory=TestWorkspace.create(); }
    @AfterEach void removeWorkspace() throws Exception { TestWorkspace.delete(directory); }

    @Test void appliesOrderedIdempotentUpdatesAndRecoversFromDisk() throws Exception {
        Path file=directory.resolve("barrel.bin");
        IndexBarrel barrel=new IndexBarrel("test",file);
        try {
            PageRecord first=new PageRecord("https://a.test/","A","distributed search",Set.of("distributed","search"),Set.of("https://b.test/"));
            PageRecord second=new PageRecord("https://b.test/","B","distributed systems",Set.of("distributed","systems"),Set.of());
            barrel.apply(new UpdateEnvelope(1,first));
            barrel.apply(new UpdateEnvelope(1,first));
            barrel.apply(new UpdateEnvelope(2,second));
            assertEquals(2,barrel.lastSequence());
            assertThrows(RemoteException.class,()->barrel.apply(new UpdateEnvelope(4,second)));
            assertEquals(1,barrel.search(java.util.List.of("distributed")).get(0).incomingLinks());
            assertEquals(java.util.List.of("https://a.test/"),barrel.backlinks("https://b.test/"));
            assertEquals(3,barrel.stats().get("terms"));
            assertEquals(4,barrel.stats().get("postings"));
        } finally { UnicastRemoteObject.unexportObject(barrel,true); }

        IndexBarrel restarted=new IndexBarrel("test",file);
        try {
            assertEquals(2,restarted.lastSequence());
            assertEquals(2,restarted.search(java.util.List.of("distributed")).size());
        } finally { UnicastRemoteObject.unexportObject(restarted,true); }
    }
}
