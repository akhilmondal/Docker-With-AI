package com.akm.ride;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("rides")
public record Ride(@Id String id, String bikeNumber, String riderName, String route, String status) {}
