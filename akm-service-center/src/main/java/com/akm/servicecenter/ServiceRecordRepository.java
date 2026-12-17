package com.akm.servicecenter;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ServiceRecordRepository extends JpaRepository<ServiceRecord, Long> {
    Optional<ServiceRecord> findTopByBikeNumberOrderByServiceDateDesc(String bikeNumber);
}
