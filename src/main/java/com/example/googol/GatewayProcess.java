package com.example.googol;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

@Component
@ConditionalOnProperty(name="googol.role",havingValue="gateway",matchIfMissing=true)
public class GatewayProcess implements ApplicationRunner {
    private final GatewayService gateway;
    private final int port;
    private final int httpPort;
    private Registry registry;
    public GatewayProcess(GatewayService gateway,@Value("${googol.gateway.rmi-port:2098}") int port,
                          @Value("${server.port:8080}") int httpPort){this.gateway=gateway;this.port=port;this.httpPort=httpPort;}
    @Override public void run(ApplicationArguments args)throws Exception{
        registry=LocateRegistry.createRegistry(port);registry.rebind("GoogolGateway",gateway);
        System.out.printf("Gateway RMI disponível na porta %d; interface Web em http://localhost:%d%n",port,httpPort);
    }
    @PreDestroy public void close(){if(registry!=null)try{UnicastRemoteObject.unexportObject(registry,true);}catch(Exception ignored){}}
}
