package com.example.googol;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.concurrent.Callable;

/** Re-resolves the RMI Gateway and retries client operations after a transport failure. */
public final class GatewayCalls {
    private final String host;private final int port;
    public GatewayCalls(String host,int port){this.host=host;this.port=port;}
    public GatewayRemote lookup()throws Exception{
        Registry registry=LocateRegistry.getRegistry(host,port);
        return(GatewayRemote)registry.lookup("GoogolGateway");
    }
    public <T>T retry(Callable<T> operation)throws Exception{
        Exception last=null;
        for(int attempt=0;attempt<20;attempt++)try{return operation.call();}
        catch(IllegalArgumentException e){throw e;}
        catch(Exception e){last=e;if(attempt<19)try{Thread.sleep(Math.min(4000L,250L<<Math.min(attempt,4)));}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw interrupted;}}
        throw new IllegalStateException("A Gateway RMI não respondeu após vinte tentativas; confirma se o processo está ativo e volta a tentar.",last);
    }
    public <T>T invoke(RemoteOperation<T> operation)throws Exception{return retry(()->operation.call(lookup()));}
    @FunctionalInterface public interface RemoteOperation<T>{T call(GatewayRemote gateway)throws Exception;}
}
