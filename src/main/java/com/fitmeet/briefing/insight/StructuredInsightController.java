package com.fitmeet.briefing.insight;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class StructuredInsightController {
    private final StructuredInsightService service;
    public StructuredInsightController(StructuredInsightService service) { this.service = service; }

    @GetMapping("/api/v2/insights/{id}")
    public ResponseEntity<ObjectNode> detail(@PathVariable String id) {
        return service.published(id).map(value -> ResponseEntity.ok().header("Cache-Control", "no-store").body(value))
            .orElseGet(() -> ResponseEntity.status(404).header("Cache-Control", "no-store").build());
    }

    @GetMapping("/api/v2/instruments/{symbol}/insights")
    public ResponseEntity<List<ObjectNode>> list(@PathVariable String symbol) {
        if (!List.of("CAMT", "SPCX").contains(symbol)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.list(symbol));
    }
}
