package com.akm.ride;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rides")
class RideController {
    private final RideRepository repo;
    private final ServiceCenterClient serviceCenter;

    RideController(RideRepository repo, ServiceCenterClient serviceCenter) {
        this.repo = repo;
        this.serviceCenter = serviceCenter;
    }

    @PostMapping
    ResponseEntity<?> start(@RequestBody Ride ride) {
        if (serviceCenter.isOverdue(ride.bikeNumber())) {
            return ResponseEntity.status(409)
                    .body(Map.of("error", "Servicing overdue for " + ride.bikeNumber()));
        }
        return ResponseEntity.ok(repo.save(
                new Ride(null, ride.bikeNumber(), ride.riderName(), ride.route(), "STARTED")));
    }

    @GetMapping
    List<Ride> all() { return repo.findAll(); }
}
