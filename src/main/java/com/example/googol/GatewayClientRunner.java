package com.example.googol;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Scanner;

@Component
@ConditionalOnProperty(name="googol.role",havingValue="client")
public class GatewayClientRunner implements ApplicationRunner {
    private final String host;private final int port;
    public GatewayClientRunner(@Value("${googol.gateway.host:localhost}")String host,@Value("${googol.gateway.rmi-port:2098}")int port){this.host=host;this.port=port;}
    @Override public void run(ApplicationArguments args)throws Exception{
        GatewayCalls calls=new GatewayCalls(host,port);
        System.out.println("Googol RMI Client. Comandos: search <termos>, index <URL>, backlinks <URL>, stats, exit");
        try(Scanner scanner=new Scanner(System.in)) { while(scanner.hasNextLine()){
            String line=scanner.nextLine().trim();if(line.equalsIgnoreCase("exit"))break;
            int space=line.indexOf(' ');String command=space<0?line:line.substring(0,space);String value=space<0?"":line.substring(space+1).trim();
            try{switch(command.toLowerCase()){
                case"search"->{for(SearchHit hit:calls.invoke(g->g.search(value)))System.out.printf("%s%n%s%n%s%nLigações: %d%n%n",hit.title(),hit.url(),hit.snippet(),hit.incomingLinks());}
                case"index"->{calls.invoke(g->{g.submitUrl(value);return null;});System.out.println("URL adicionado à fila.");}
                case"backlinks"->calls.invoke(g->g.backlinks(value)).forEach(System.out::println);
                case"stats"->System.out.println(calls.invoke(GatewayRemote::stats));
                case"help"->System.out.println("search <termos> | index <URL> | backlinks <URL> | stats | exit");
                default->System.out.println("Comando desconhecido. Escreve help para obter ajuda.");
            }}catch(Exception e){System.err.println("Operação falhou: "+e.getMessage());}
        }}
    }
}
