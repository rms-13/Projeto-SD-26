package com.example.googol;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@ConditionalOnProperty(name="googol.role",havingValue="gateway",matchIfMissing=true)
public class WebController {
    private final WebGatewayClient client;
    public WebController(WebGatewayClient client){this.client=client;}
    @GetMapping("/") public String home(@RequestParam(required=false)String q,@RequestParam(defaultValue="0")int page,Model model)throws Exception{
        model.addAttribute("query",q==null?"":q);
        if(q!=null&&!q.isBlank()){
            List<SearchHit> hits=client.search(q);int safePage=Math.max(0,page),from=Math.min(safePage*10,hits.size()),to=Math.min(from+10,hits.size());
            model.addAttribute("hits",hits.subList(from,to));model.addAttribute("page",safePage);
            model.addAttribute("hasPrevious",safePage>0);model.addAttribute("hasNext",to<hits.size());model.addAttribute("resultCount",hits.size());
        }return"index";
    }
    @PostMapping("/urls")public String addUrl(@RequestParam String url,RedirectAttributes redirect){
        try{client.submitUrl(url);redirect.addFlashAttribute("notice","URL adicionado à fila de indexação.");}
        catch(Exception e){redirect.addFlashAttribute("error",e.getMessage());}return"redirect:/";
    }
    @GetMapping("/backlinks")public String backlinks(@RequestParam String url,Model model)throws Exception{
        model.addAttribute("url",url);model.addAttribute("links",client.backlinks(url));return"backlinks";
    }
    @GetMapping("/stats")public String stats(Model model)throws Exception{model.addAttribute("stats",client.stats());return"stats";}
    @GetMapping(value="/stats/events",produces="text/event-stream")public SseEmitter statsEvents(){return client.subscribe();}
    @ExceptionHandler(Exception.class)public String handle(Exception e,Model model){
        model.addAttribute("message",e.getMessage()==null?"Ocorreu um erro inesperado.":e.getMessage());return"error";
    }
}
