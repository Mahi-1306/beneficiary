package com.example.beneficiary_system_v2.scheme;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "government_schemes")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GovernmentScheme {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 500)
    private String schemeName;

    private String slug;
    private String category;
    private String level;

    @Lob
    private String description;

    @Lob
    private String benefits;

    @Lob
    private String eligibility;

    @Lob
    private String documentsRequired;

    @Lob
    private String application;

    @Column(length = 2048)
    private String officialLink;

    @Column(length = 2048)
    private String applicationLink;

    @Column(length = 2048)
    private String applicationUrl;

    private String state;
    private String department;
    private String ministry;
    private String beneficiaryType;

    // Structured Eligibility Criteria
    private Integer ageMin;
    private Integer ageMax;
    private Long incomeMax;
    private String genderCriteria;
    private String casteCriteria;
    private Boolean bplRequired;
    private Boolean disabilityRequired;
    private String residenceCriteria;

    @Lob
    private String keywords;

    private String status;
    @Column(length = 64)
    private String availabilityStatus;
    private LocalDate launchDate;
    private LocalDate verificationDate;
    @Column(length = 512)
    private String verificationSource;
    private Integer eligibilityScore;
    private Boolean active;
    private Long recommendationCount;
    private LocalDateTime lastUpdated;

    @Column(nullable = false)
    @Builder.Default
    private String source = "MANUAL";

    @Column(nullable = false)
    @Builder.Default
    private Boolean verified = true;
}
