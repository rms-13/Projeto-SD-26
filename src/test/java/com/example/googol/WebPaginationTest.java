package com.example.googol;

import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WebPaginationTest {
    @Test void rendersAtMostTenResultsAndAdvancesToTheRemainder() throws Exception {
        List<SearchHit> hits=java.util.stream.IntStream.range(0,11)
                .mapToObj(i->new SearchHit("https://example.test/"+i,"Page "+i,"Snippet",0)).toList();
        WebGatewayClient client=new WebGatewayClient("localhost",2098){
            @Override public List<SearchHit> search(String query){return hits;}
        };
        WebController controller=new WebController(client);

        Model first=new ExtendedModelMap();
        assertEquals("index",controller.home("terms",0,first));
        assertEquals(10,((List<?>)first.getAttribute("hits")).size());
        assertEquals(true,first.getAttribute("hasNext"));

        Model second=new ExtendedModelMap();
        controller.home("terms",1,second);
        assertEquals(1,((List<?>)second.getAttribute("hits")).size());
        assertEquals(false,second.getAttribute("hasNext"));
    }
}
