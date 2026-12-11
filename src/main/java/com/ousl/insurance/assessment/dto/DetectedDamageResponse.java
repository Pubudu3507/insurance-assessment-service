package com.ousl.insurance.assessment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import com.ousl.insurance.assessment.model.DamageType;

public record DetectedDamageResponse(

        @JsonProperty("damage_type")
        DamageType damageType,

        @JsonProperty("rate_lkr")
        int rateLkr

) {
}