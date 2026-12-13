package com.example.googol;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.net.ServerSocket;
import java.rmi.registry.LocateRegistry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class StatsStreamTest {
    @Test void opensStreamImmediatelyAndDeliversRmiChanges() throws Exception {
        var directory=TestWorkspace.create();
        int port;
        try(var socket=new ServerSocket(0)){port=socket.getLocalPort();}
        var registry=LocateRegistry.createRegistry(port);
        var gateway=new GatewayService(directory.toString(),"localhost:65530",60,0);
        registry.rebind("GoogolGateway",gateway);
        var client=new WebGatewayClient("localhost",port);
        var mvc=MockMvcBuilders.standaloneSetup(new WebController(client)).build();
        try {
            var result=mvc.perform(get("/stats/events").accept("text/event-stream"))
                    .andExpect(status().isOk()).andExpect(request().asyncStarted())
                    .andExpect(content().contentTypeCompatibleWith("text/event-stream")).andReturn();
            assertTrue(result.getResponse().getContentAsString().contains("event:ready"));
            assertFalse(result.getResponse().getContentAsString().contains("event:change"));
            new GatewayCalls("localhost",port).invoke(g->{g.submitUrl("https://stream.test/");return null;});
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(!result.getResponse().getContentAsString().contains("\"queuedUrls\":1")&&System.nanoTime()<deadline)Thread.sleep(20);
            String body=result.getResponse().getContentAsString();
            assertTrue(body.contains("event:change"),body);
            assertTrue(body.contains("\"queuedUrls\":1"),body);
            ((org.springframework.mock.web.MockAsyncContext)result.getRequest().getAsyncContext()).complete();
        } finally {
            gateway.close();
            UnicastRemoteObject.unexportObject(registry,true);
            TestWorkspace.delete(directory);
        }
    }
}