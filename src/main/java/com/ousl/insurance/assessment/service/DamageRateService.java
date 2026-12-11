package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.DamageType;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class DamageRateService {

    // Predefined damage repair rates in LKR
    private static final Map<DamageType, Integer>
            DAMAGE_RATES_LKR = Map.of(

            DamageType.Bumper_Damage, 25000,

            DamageType.Windscreen_Damage, 65000
    );

    // Return the predefined rate for a damage type
    public int getRate(DamageType damageType) {

        if (damageType == null) {
            throw new IllegalArgumentException(
                    "Damage type must not be null"
            );
        }

        Integer rate = DAMAGE_RATES_LKR.get(damageType);

        if (rate == null) {
            throw new IllegalArgumentException(
                    "Unsupported damage type"
            );
        }

        return rate;
    }

    // Apply predefined damage rates to an assessment
    public void applyDamageRates(
            Assessment assessment,
            List<DamageType> damageTypes) {

        if (assessment == null) {
            throw new IllegalArgumentException(
                    "Assessment must not be null"
            );
        }

        if (damageTypes == null) {
            throw new IllegalArgumentException(
                    "Damage list must not be null"
            );
        }

        if (damageTypes.stream()
                .anyMatch(Objects::isNull)) {

            throw new IllegalArgumentException(
                    "Damage list contains an invalid damage type"
            );
        }

        for (DamageType damageType : damageTypes) {

            int rate = getRate(damageType);

            assessment.addDamage(damageType, rate);
        }
    }
}