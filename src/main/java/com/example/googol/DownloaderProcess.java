package com.example.googol;

import jakarta.annotation.PreDestroy;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

@Component
@ConditionalOnProperty(name="googol.role",havingValue="downloader")
public class DownloaderProcess implements ApplicationRunner {
    private static final Pattern TOKEN=Pattern.compile("[^\\p{L}\\p{N}]+");
    private final String host,id;
    private final int port;
    private final AtomicBoolean running=new AtomicBoolean(true);
    private Thread worker;
    public DownloaderProcess(@Value("${googol.gateway.host:localhost}")String host,
                             @Value("${googol.gateway.rmi-port:2098}")int port,
                             @Value("${googol.downloader.id:}")String id){this.host=host;this.port=port;this.id=id.isBlank()?UUID.randomUUID().toString():id;}
    @Override public void run(ApplicationArguments args){worker=new Thread(this::work,"googol-downloader-"+id);worker.setDaemon(false);worker.start();}
    private void work(){GatewayRemote gateway=null;boolean registered=false;
        while(running.get()&&!Thread.currentThread().isInterrupted())try{
            if(gateway==null){Registry registry=LocateRegistry.getRegistry(host,port);gateway=(GatewayRemote)registry.lookup("GoogolGateway");gateway.registerDownloader(id);registered=true;}
            gateway.heartbeatDownloader(id);WorkLease lease=gateway.leaseUrl(id);
            if(lease==null){Thread.sleep(500);continue;}
            try{
                Document document=Jsoup.connect(lease.url()).userAgent("GoogolBot/1.0 (academic crawler)").timeout(10000).maxBodySize(2_000_000).get();
                Set<String> links=new HashSet<>();
                for(Element a:document.select("a[href]")){String link=a.absUrl("href");if(link.startsWith("http://")||link.startsWith("https://"))try{links.add(UrlTools.normalize(link));}catch(IllegalArgumentException ignored){}}
                String text=document.text();Set<String> words=new HashSet<>();
                for(String word:TOKEN.split(text.toLowerCase(Locale.ROOT)))if(!word.isBlank())words.add(word);
                PageRecord page=new PageRecord(lease.url(),Optional.ofNullable(document.title()).filter(s->!s.isBlank()).orElse(lease.url()),
                        text.length()>240?text.substring(0,240)+"…":text,words,links);
                gateway.completeUrl(lease,page,links);
            }catch(Exception failure){gateway.failUrl(lease,failure.getMessage());}
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(Exception connection){gateway=null;if(registered){try{Registry r=LocateRegistry.getRegistry(host,port);((GatewayRemote)r.lookup("GoogolGateway")).unregisterDownloader(id);}catch(Exception ignored){}registered=false;}
            try{Thread.sleep(1000);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
        if(registered&&gateway!=null)try{gateway.unregisterDownloader(id);}catch(Exception ignored){}
    }
    @PreDestroy public void close(){running.set(false);if(worker!=null)worker.interrupt();}
}
