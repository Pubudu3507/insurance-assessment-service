
package com.ousl.insurance.assessment.exception;

import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.ousl.insurance.assessment.controller.AiAssessmentController;

@RestControllerAdvice(
        assignableTypes = {AiAssessmentController.class, com.ousl.insurance.assessment.controller.DirectAssessmentController.class}
)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AiAssessmentExceptionHandler {

    @ExceptionHandler(AiClassificationException.class)
    public ResponseEntity<Map<String, Object>>
            handleAiClassificationException() {

        HttpStatus status =
                HttpStatus.SERVICE_UNAVAILABLE;

        Map<String, Object> response = Map.of(

                "status",
                status.value(),

                "error",
                status.getReasonPhrase(),

                "message",
                "AI assessment could not be performed. "
                + "Check the image and AWS service availability."
        );

        return ResponseEntity
                .status(status)
                .body(response);
    }
}
