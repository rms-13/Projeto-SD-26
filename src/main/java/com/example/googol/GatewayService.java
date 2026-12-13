package com.example.googol;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

@Service
@ConditionalOnProperty(name="googol.role",havingValue="gateway",matchIfMissing=true)
public class GatewayService extends UnicastRemoteObject implements GatewayRemote {
    private static final Pattern TOKEN_SPLIT=Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final long LEASE_MILLIS=60_000;
    private final Path stateFile;
    private final List<String> endpoints;
    private final int leaseSeconds;
    private int nextBarrelIndex;
    private GatewaySnapshot state;
    private final List<GatewayStatsListener> listeners=new CopyOnWriteArrayList<>();
    private final ConcurrentMap<String,Long> downloaderHeartbeats=new ConcurrentHashMap<>();
    private final ScheduledExecutorService background=Executors.newScheduledThreadPool(2,r->{Thread t=new Thread(r,"googol-gateway-background");t.setDaemon(true);return t;});

    public GatewayService(@Value("${googol.data-dir:data/gateway}") String dataDir,
                          @Value("${googol.barrel-endpoints:localhost:2099,localhost:2100}") String configuredEndpoints,
                          @Value("${googol.lease-seconds:60}") int leaseSeconds,
                          @Value("${googol.gateway.rmi-object-port:2198}") int remoteObjectPort) throws RemoteException {
        super(remoteObjectPort); this.stateFile=Path.of(dataDir,"gateway-state.bin");
        this.endpoints=Arrays.stream(configuredEndpoints.split(",")).map(String::trim).filter(s->!s.isEmpty()).toList();
        this.leaseSeconds=Math.max(10,leaseSeconds);
        if(this.endpoints.isEmpty())throw new RemoteException("É necessária pelo menos uma réplica Storage Barrel.");
        try { state=ObjectFiles.read(stateFile,GatewaySnapshot.class,new GatewaySnapshot()); }
        catch(IOException e){throw new RemoteException("Não foi possível carregar o estado persistente da Gateway",e);}
        background.scheduleWithFixedDelay(this::recoverQuietly,0,2,TimeUnit.SECONDS);
        background.scheduleWithFixedDelay(this::requeueExpiredQuietly,1,3,TimeUnit.SECONDS);
    }

    @Override public synchronized void submitUrl(String raw) throws RemoteException {
        GatewaySnapshot next=copyState();enqueue(next,UrlTools.normalize(raw));
        commit(next);notifyListeners();
    }

    @Override public synchronized WorkLease leaseUrl(String downloaderId) throws RemoteException {
        long now=System.currentTimeMillis();GatewaySnapshot next=copyState();boolean changed=requeueExpired(next,now);
        for(QueueItem item:new ArrayList<>(next.queue.values())) {
            if(item.state().equals("QUEUED")&&item.retryAt()<=now) {
                String token=UUID.randomUUID().toString();
                WorkLease lease=new WorkLease(item.url(),token,now+leaseSeconds*1000L);
                next.queue.put(item.url(),new QueueItem(item.url(),"LEASED",token,lease.expiresAtMillis(),0,item.attempts(),item.lastError()));
                commit(next);notifyListeners();return lease;
            }
        }
        if(changed){commit(next);notifyListeners();}
        return null;
    }

    @Override public synchronized void completeUrl(WorkLease lease,PageRecord page,Set<String> discoveredLinks) throws RemoteException {
        QueueItem item=state.queue.get(lease.url());
        if(item!=null&&item.state().equals("DONE"))return; // Idempotent response-loss retry.
        validateLease(lease,item);
        if(!UrlTools.normalize(page.url()).equals(lease.url()))throw new RemoteException("O documento não corresponde ao URL atribuído.");
        GatewaySnapshot next=copyState();long seq=next.sequence+1;
        next.outbox.put(seq,new UpdateEnvelope(seq,page));next.sequence=seq;
        next.queue.put(lease.url(),new QueueItem(lease.url(),"DONE","",0,0,item.attempts(),""));
        for(String link:discoveredLinks)try{enqueue(next,UrlTools.normalize(link));}catch(IllegalArgumentException ignored){}
        commit(next);notifyListeners();recoverQuietly();
    }

    @Override public synchronized void failUrl(WorkLease lease,String reason) throws RemoteException {
        QueueItem item=state.queue.get(lease.url());
        if(item==null||!item.state().equals("LEASED")||!item.token().equals(lease.token()))return;
        int attempts=item.attempts()+1;long delay=Math.min(60_000L,1000L<<Math.min(attempts,6));GatewaySnapshot next=copyState();
        next.queue.put(item.url(),new QueueItem(item.url(),"QUEUED","",0,System.currentTimeMillis()+delay,attempts,
                reason==null?"falha sem detalhe":reason.substring(0,Math.min(500,reason.length()))));
        commit(next);notifyListeners();
    }

    @Override public void registerDownloader(String id){if(downloaderHeartbeats.putIfAbsent(id,System.currentTimeMillis())==null)notifyListeners();}
    @Override public void heartbeatDownloader(String id){downloaderHeartbeats.put(id,System.currentTimeMillis());}
    @Override public void unregisterDownloader(String id){if(downloaderHeartbeats.remove(id)!=null)notifyListeners();}

    @Override public synchronized List<SearchHit> search(String query) throws RemoteException {
        List<String> terms=Arrays.stream(TOKEN_SPLIT.split(query.toLowerCase(Locale.ROOT))).filter(s->!s.isBlank()).distinct().toList();
        if(terms.isEmpty())return List.of();
        String key=String.join(" ",terms);GatewaySnapshot counted=copyState();counted.queryCounts.merge(key,1L,Long::sum);commit(counted);
        RemoteException last=null;
        int firstEndpoint=nextBarrelIndex;
        nextBarrelIndex=(nextBarrelIndex+1)%endpoints.size();
        for(int offset=0;offset<endpoints.size();offset++) {
            String endpoint=endpoints.get((firstEndpoint+offset)%endpoints.size());
            try {
                long started=System.nanoTime();
                BarrelRemote barrel=barrel(endpoint); synchronizeReplica(barrel);
                if(barrel.lastSequence()!=state.sequence)continue;
                List<SearchHit> result=barrel.search(terms);
                GatewaySnapshot measured=copyState();measured.latencyNanos.merge(endpoint,System.nanoTime()-started,Long::sum);
                measured.latencyCounts.merge(endpoint,1L,Long::sum);commit(measured);notifyListeners();return result;
            }catch(Exception e){last=new RemoteException("Réplica indisponível: "+endpoint,e);}
        }
        notifyListeners(); throw new RemoteException("Não há nenhum Barrel ativo e atualizado para responder.",last);
    }

    @Override public synchronized List<String> backlinks(String raw) throws RemoteException {
        String url=UrlTools.normalize(raw); RemoteException last=null;
        for(String endpoint:endpoints)try{
            BarrelRemote b=barrel(endpoint); synchronizeReplica(b);
            if(b.lastSequence()==state.sequence)return b.backlinks(url);
        }catch(Exception e){last=new RemoteException("Réplica indisponível: "+endpoint,e);}
        throw new RemoteException("Não há nenhum Barrel ativo e atualizado para responder.",last);
    }

    @Override public synchronized Map<String,Object> stats() {
        List<Map<String,Object>> replicas=new ArrayList<>();
        for(String endpoint:endpoints)try {
            Map<String,Object> values=new HashMap<>(barrel(endpoint).stats());
            values.put("endpoint",endpoint); values.put("active",true); values.put("upToDate",((Number)values.get("sequence")).longValue()==state.sequence); replicas.add(values);
        }catch(Exception e){replicas.add(Map.of("endpoint",endpoint,"active",false,"upToDate",false,"error",String.valueOf(e.getMessage())));}
        List<Map<String,Object>> top=state.queryCounts.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed())
                .limit(10).map(e->Map.<String,Object>of("query",e.getKey(),"count",e.getValue())).toList();
        Map<String,Double> latency=new TreeMap<>();
        Map<String,Long> queriesByBarrel=new TreeMap<>();
        for(String endpoint:endpoints){long n=state.latencyCounts.getOrDefault(endpoint,0L);latency.put(endpoint,n==0?0.0:state.latencyNanos.getOrDefault(endpoint,0L)/100_000_000.0/n);queriesByBarrel.put(endpoint,n);}
        long pending=state.queue.values().stream().filter(q->!q.state().equals("DONE")).count();
        long queued=state.queue.values().stream().filter(q->q.state().equals("QUEUED")).count();
        long leased=state.queue.values().stream().filter(q->q.state().equals("LEASED")).count();
        long pendingReplication=replicas.stream().filter(r->!Boolean.TRUE.equals(r.get("upToDate"))).count();
        long now=System.currentTimeMillis();downloaderHeartbeats.entrySet().removeIf(e->now-e.getValue()>30_000);
        return Map.of("barrels",replicas,"topQueries",top,"averageResponseTenths",latency,"queriesByBarrel",queriesByBarrel,"queuedUrls",queued,
                "leasedUrls",leased,"pendingUrls",pending,"downloaders",downloaderHeartbeats.size(),"sequence",state.sequence,"replicasBehind",pendingReplication);
    }

    @Override public void subscribeStats(GatewayStatsListener listener) {listeners.add(listener);}
    @Override public void unsubscribeStats(GatewayStatsListener listener){listeners.remove(listener);}

    private void enqueue(GatewaySnapshot target,String url){QueueItem existing=target.queue.get(url);if(existing==null)target.queue.put(url,QueueItem.queued(url));}
    private void validateLease(WorkLease lease,QueueItem item)throws RemoteException{
        if(item==null||!item.state().equals("LEASED")||!item.token().equals(lease.token()))throw new RemoteException("Lease expirado ou inválido para "+lease.url());
    }
    private boolean requeueExpired(GatewaySnapshot target,long now){boolean changed=false;
        for(QueueItem q:new ArrayList<>(target.queue.values()))if(q.state().equals("LEASED")&&q.leaseUntil()<now){
            target.queue.put(q.url(),new QueueItem(q.url(),"QUEUED","",0,now,q.attempts()+1,"lease expirado"));changed=true;
        }return changed;
    }
    private synchronized void requeueExpiredQuietly(){try{
        long now=System.currentTimeMillis();GatewaySnapshot next=copyState();boolean changed=requeueExpired(next,now);
        changed|=downloaderHeartbeats.entrySet().removeIf(e->now-e.getValue()>30_000);
        if(changed){commit(next);notifyListeners();}
    }catch(Exception e){System.err.println("Erro a recuperar leases: "+e.getMessage());}}
    private GatewaySnapshot copyState(){GatewaySnapshot next=new GatewaySnapshot();next.sequence=state.sequence;next.outbox.putAll(state.outbox);
        next.queue.putAll(state.queue);next.queryCounts.putAll(state.queryCounts);next.latencyNanos.putAll(state.latencyNanos);next.latencyCounts.putAll(state.latencyCounts);return next;}
    private void commit(GatewaySnapshot next)throws RemoteException{try{ObjectFiles.writeAtomically(stateFile,next);state=next;}
        catch(IOException e){throw new RemoteException("Falha ao persistir estado da Gateway",e);}}
    private BarrelRemote barrel(String endpoint)throws Exception{
        int separator=endpoint.lastIndexOf(':');if(separator<=0)throw new RemoteException("Endpoint inválido: "+endpoint);
        Registry r=LocateRegistry.getRegistry(endpoint.substring(0,separator),Integer.parseInt(endpoint.substring(separator+1)));
        return(BarrelRemote)r.lookup("GoogolBarrel");
    }
    private void synchronizeReplica(BarrelRemote barrel)throws RemoteException{
        long last=barrel.lastSequence();if(last>state.sequence)throw new RemoteException("Barrel tem sequência desconhecida superior à Gateway.");
        for(UpdateEnvelope update:state.outbox.tailMap(last+1).values())barrel.apply(update);
    }
    private synchronized void recoverQuietly(){
        boolean recovered=false;
        for(String endpoint:endpoints)try{BarrelRemote replica=barrel(endpoint);long before=replica.lastSequence();synchronizeReplica(replica);recovered|=replica.lastSequence()>before;}
        catch(Exception ignored){}
        if(recovered)notifyListeners();
    }
    private void notifyListeners(){Map<String,Object> snapshot=stats();for(GatewayStatsListener listener:listeners)CompletableFuture.runAsync(()->{try{listener.changed(snapshot);}catch(Exception e){listeners.remove(listener);}});}

    @PreDestroy public void close(){background.shutdownNow();try{UnicastRemoteObject.unexportObject(this,true);}catch(Exception ignored){}}
}
