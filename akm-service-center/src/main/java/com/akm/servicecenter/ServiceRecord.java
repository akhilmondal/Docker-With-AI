package com.akm.servicecenter;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
public class ServiceRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String bikeNumber;
    public String centerName;
    public LocalDate serviceDate;   // practice ke liye public fields, getters ki zaroorat nahi
}
