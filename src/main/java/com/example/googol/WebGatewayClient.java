package com.example.googol;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.rmi.server.UnicastRemoteObject;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(name="googol.role",havingValue="gateway",matchIfMissing=true)
public class WebGatewayClient {
    private final GatewayCalls calls;
    private final Map<SseEmitter,GatewayStatsListener> subscriptions=new ConcurrentHashMap<>();
    public WebGatewayClient(@Value("${googol.gateway.host:localhost}")String host,@Value("${googol.gateway.rmi-port:2098}")int port){this.calls=new GatewayCalls(host,port);}
    public GatewayRemote gateway()throws Exception{return calls.retry(calls::lookup);}
    public void submitUrl(String url)throws Exception{calls.invoke(g-> {g.submitUrl(url);return null;});}
    public java.util.List<SearchHit> search(String query)throws Exception{return calls.invoke(g->g.search(query));}
    public java.util.List<String> backlinks(String url)throws Exception{return calls.invoke(g->g.backlinks(url));}
    public Map<String,Object> stats()throws Exception{return calls.invoke(GatewayRemote::stats);}
    public SseEmitter subscribe(){SseEmitter emitter=new SseEmitter(0L);
        try{
            GatewayStatsListener listener=new GatewayStatsListenerImpl(emitter);subscriptions.put(emitter,listener);
            emitter.onCompletion(()->remove(emitter));emitter.onTimeout(()->remove(emitter));emitter.onError(e->remove(emitter));
            calls.invoke(g->{g.subscribeStats(listener);return null;});
            emitter.send(SseEmitter.event().name("ready").data("connected"));
        }catch(Exception e){remove(emitter);emitter.completeWithError(e);}
        return emitter;
    }
    private void remove(SseEmitter emitter){GatewayStatsListener listener=subscriptions.remove(emitter);if(listener==null)return;
        try{calls.invoke(g->{g.unsubscribeStats(listener);return null;});}catch(Exception ignored){}
        try{UnicastRemoteObject.unexportObject((UnicastRemoteObject)listener,true);}catch(Exception ignored){}
    }
    private static final class GatewayStatsListenerImpl extends UnicastRemoteObject implements GatewayStatsListener{
        private final SseEmitter emitter;
        GatewayStatsListenerImpl(SseEmitter emitter)throws java.rmi.RemoteException{super(0);this.emitter=emitter;}
        @Override public void changed(Map<String,Object> snapshot)throws java.rmi.RemoteException{
            try{emitter.send(SseEmitter.event().name("change").data(snapshot));}
            catch(Exception e){throw new java.rmi.RemoteException("Cliente de estatísticas desligado",e);}
        }
    }
}
