package com.example.googol;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

@Component
@ConditionalOnProperty(name="googol.role", havingValue="barrel")
public class BarrelProcess implements ApplicationRunner {
    private final int port;
    private final int remoteObjectPort;
    private final String name;
    private final String dataDir;
    private Registry registry;
    private IndexBarrel barrel;

    public BarrelProcess(@Value("${googol.rmi.port:2099}") int port,
                         @Value("${googol.barrel.rmi-object-port:2199}") int remoteObjectPort,
                         @Value("${googol.barrel.name:barrel}") String name,
                         @Value("${googol.data-dir:data}") String dataDir) {
        this.port=port; this.remoteObjectPort=remoteObjectPort; this.name=name; this.dataDir=dataDir;
    }
    @Override public void run(ApplicationArguments args) throws Exception {
        registry=LocateRegistry.createRegistry(port);
        barrel=new IndexBarrel(name, Path.of(dataDir,"index.bin"),remoteObjectPort);
        registry.rebind("GoogolBarrel",barrel);
        System.out.printf("Storage Barrel %s disponível em RMI na porta %d%n",name,port);
    }
    @PreDestroy public void close() {
        if (barrel!=null) try { UnicastRemoteObject.unexportObject(barrel,true); } catch(Exception ignored) {}
        if (registry!=null) try { UnicastRemoteObject.unexportObject(registry,true); } catch(Exception ignored) {}
    }
}
