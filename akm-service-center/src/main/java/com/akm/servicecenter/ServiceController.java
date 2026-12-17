package com.akm.servicecenter;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/service")
class ServiceController {
    private final ServiceRecordRepository repo;
    ServiceController(ServiceRecordRepository repo) { this.repo = repo; }

    @PostMapping("/records")
    ServiceRecord add(@RequestBody ServiceRecord r) { return repo.save(r); }

    @GetMapping("/records")
    List<ServiceRecord> all() { return repo.findAll(); }

    // 180 din se purani servicing (ya koi record nahi) = overdue
    @GetMapping("/{bikeNumber}/overdue")
    Map<String, Object> overdue(@PathVariable String bikeNumber) {
        boolean overdue = repo.findTopByBikeNumberOrderByServiceDateDesc(bikeNumber)
                .map(r -> r.serviceDate.isBefore(LocalDate.now().minusDays(180)))
                .orElse(true);
        return Map.of("bikeNumber", bikeNumber, "overdue", overdue);
    }
}
