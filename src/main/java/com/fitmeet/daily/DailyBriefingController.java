package com.fitmeet.daily;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class DailyBriefingController {
    private final DailyBriefingService service;
    public DailyBriefingController(DailyBriefingService service){this.service=service;}
    @GetMapping("/api/v1/daily-briefings/{symbol}")
    public ResponseEntity<ObjectNode> latest(@PathVariable String symbol,@RequestParam(required=false) LocalDate sessionDate){
        if(!Set.of("CAMT","SPCX","AVGO","QQQ","SPY").contains(symbol))return ResponseEntity.notFound().header("Cache-Control","no-store").build();
        return ResponseEntity.ok().header("Cache-Control","no-store").body(service.latest(symbol,sessionDate));
    }
    @GetMapping("/api/v1/daily-publications/{id}")
    public ResponseEntity<ObjectNode> fixed(@PathVariable String id){return service.published(id)
        .map(body->ResponseEntity.ok().header("Cache-Control","no-store").body(body))
        .orElseGet(()->ResponseEntity.notFound().header("Cache-Control","no-store").build());}
}
