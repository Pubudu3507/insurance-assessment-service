package com.ousl.insurance.assessment;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.service.DamageRateService;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class DamageRateServiceTest {

    private final DamageRateService damageRateService =
            new DamageRateService();

    private Assessment createAssessment() {

        return new Assessment(
                "JOB-001",
                "CLM-001",
                "IMG-001"
        );
    }

    // Test 01 - Verify all supported damage rates
    @Test
    void shouldReturnCorrectDamageRates() {

        assertEquals(
                2,
                DamageType.values().length
        );

        assertEquals(
                25000,
                damageRateService.getRate(
                        DamageType.Bumper_Damage
                )
        );

        assertEquals(
                65000,
                damageRateService.getRate(
                        DamageType.Windscreen_Damage
                )
        );
    }

    // Test 02 - Calculate a single damage cost
    @Test
    void shouldCalculateSingleDamageCost() {

        Assessment assessment = createAssessment();

        damageRateService.applyDamageRates(
                assessment,
                List.of(DamageType.Windscreen_Damage)
        );

        assertEquals(
                65000,
                assessment.getTotalEstimatedLkr()
        );

        assertEquals(
                1,
                assessment.getDetectedDamages().size()
        );
    }

    // Test 03 - Calculate both damage costs
    @Test
    void shouldCalculateAllDamageCosts() {

        Assessment assessment = createAssessment();

        damageRateService.applyDamageRates(
                assessment,
                List.of(
                        DamageType.Bumper_Damage,
                        DamageType.Windscreen_Damage
                )
        );

        assertEquals(
                90000,
                assessment.getTotalEstimatedLkr()
        );

        assertEquals(
                2,
                assessment.getDetectedDamages().size()
        );
    }

    // Test 04 - Prevent duplicate damage charges
    @Test
    void shouldIgnoreDuplicateDamageTypes() {

        Assessment assessment = createAssessment();

        damageRateService.applyDamageRates(
                assessment,
                List.of(
                        DamageType.Bumper_Damage,
                        DamageType.Bumper_Damage,
                        DamageType.Windscreen_Damage,
                        DamageType.Windscreen_Damage
                )
        );

        assertEquals(
                90000,
                assessment.getTotalEstimatedLkr()
        );

        assertEquals(
                2,
                assessment.getDetectedDamages().size()
        );
    }

    // Test 05 - No supported damage detected
    @Test
    void shouldReturnZeroWhenNoDamageDetected() {

        Assessment assessment = createAssessment();

        damageRateService.applyDamageRates(
                assessment,
                List.of()
        );

        assertEquals(
                0,
                assessment.getTotalEstimatedLkr()
        );

        assertTrue(
                assessment.getDetectedDamages().isEmpty()
        );

        assertTrue(
                assessment.isReviewRequired()
        );
    }

    // Test 06 - Handle invalid input
    @Test
    void shouldRejectInvalidInput() {

        Assessment assessment = createAssessment();

        assertThrows(
                IllegalArgumentException.class,
                () -> damageRateService.getRate(null)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> damageRateService.applyDamageRates(
                        assessment,
                        null
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> damageRateService.applyDamageRates(
                        null,
                        List.of(DamageType.Bumper_Damage)
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> damageRateService.applyDamageRates(
                        assessment,
                        Arrays.asList(
                                DamageType.Bumper_Damage,
                                null
                        )
                )
        );

        assertEquals(
                0,
                assessment.getTotalEstimatedLkr()
        );
    }

    // Test 07 - Protect completed assessments
    @Test
    void shouldRejectDamageForCompletedAssessment() {

        Assessment assessment = createAssessment();

        assessment.markCompleted();

        assertThrows(
                IllegalStateException.class,
                () -> damageRateService.applyDamageRates(
                        assessment,
                        List.of(DamageType.Bumper_Damage)
                )
        );
    }
}