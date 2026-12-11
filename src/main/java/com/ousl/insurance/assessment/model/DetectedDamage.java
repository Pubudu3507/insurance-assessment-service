package com.ousl.insurance.assessment.model;

import jakarta.persistence.*;

@Entity
@Table(
        name = "detected_damages",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_assessment_damage_type",
                        columnNames = {
                                "assessment_id",
                                "damage_type"
                        }
                )
        }
)
public class DetectedDamage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "damage_id")
    private Long damageId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Enumerated(EnumType.STRING)
    @Column(name = "damage_type", nullable = false)
    private DamageType damageType;

    @Column(name = "rate_lkr", nullable = false)
    private int rateLkr;

    protected DetectedDamage() {
    }

    DetectedDamage(Assessment assessment,
                   DamageType damageType,
                   int rateLkr) {

        this.assessment = assessment;
        this.damageType = damageType;
        this.rateLkr = rateLkr;
    }

    public Long getDamageId() {
        return damageId;
    }

    public Assessment getAssessment() {
        return assessment;
    }

    public DamageType getDamageType() {
        return damageType;
    }

    public int getRateLkr() {
        return rateLkr;
    }
}