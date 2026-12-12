package com.paysave.web;

import com.paysave.service.SeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dev/demo only: wipes and reloads the synthetic 50+ record batch. Requires a merchant-admin JWT. */
@RestController
@RequestMapping("/api/seed")
@RequiredArgsConstructor
public class SeedController {

    private final SeedService seedService;

    @PostMapping
    public ResponseEntity<SeedService.SeedSummary> seed() {
        return ResponseEntity.ok(seedService.seed());
    }
}
