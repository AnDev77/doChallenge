package com.fitmeet.briefing;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fitmeet.instruments.InstrumentCatalog;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BriefingController {
    private final JavaBriefingPublication javaPublication;
    private final InstrumentCatalog instruments;

    public BriefingController(JavaBriefingPublication javaPublication, InstrumentCatalog instruments) {
        this.javaPublication = javaPublication;
        this.instruments = instruments;
    }

    @GetMapping("/api/v1/briefings/{symbol}")
    public ResponseEntity<ObjectNode> lookup(
            @PathVariable String symbol, @RequestParam(defaultValue = "7d") String window
    ) {
        if ((!"7d".equals(window) && !"30d".equals(window))
                || instruments.list().stream().noneMatch(instrument -> instrument.symbol().equals(symbol))) {
            return ResponseEntity.badRequest().build();
        }
        ObjectNode result = javaPublication.lookup(symbol, "30d".equals(window) ? 30 : 7);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
}
