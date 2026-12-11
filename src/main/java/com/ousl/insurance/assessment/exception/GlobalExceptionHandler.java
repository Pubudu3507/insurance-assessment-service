package com.ousl.insurance.assessment.exception;

import jakarta.persistence.EntityNotFoundException;

import org.springframework.dao.DataIntegrityViolationException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.http.converter
        .HttpMessageNotReadableException;

import org.springframework.web.bind
        .MethodArgumentNotValidException;

import org.springframework.web.method.annotation
        .MethodArgumentTypeMismatchException;

import org.springframework.web.bind.annotation
        .ExceptionHandler;

import org.springframework.web.bind.annotation
        .RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // Handle missing assessment records
    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<Map<String, Object>>
            handleNotFound(EntityNotFoundException ex) {

        return buildError(
                HttpStatus.NOT_FOUND,
                "Requested assessment was not found"
        );
    }

    // Handle invalid damage labels or arguments
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>>
            handleInvalidArgument(
                    IllegalArgumentException ex) {

        return buildError(
                HttpStatus.BAD_REQUEST,
                "Invalid input or unsupported damage type"
        );
    }

    // Handle request validation errors
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>>
            handleValidation(
                    MethodArgumentNotValidException ex) {

        String message = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .findFirst()
                .map(error ->
                        error.getField() + ": "
                                + error.getDefaultMessage()
                )
                .orElse("Invalid request data");

        return buildError(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    // Handle invalid JSON requests
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>>
            handleInvalidJson(
                    HttpMessageNotReadableException ex) {

        return buildError(
                HttpStatus.BAD_REQUEST,
                "Invalid or malformed JSON request"
        );
    }

    // Handle invalid UUID and parameter formats
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>>
            handleInvalidParameter(
                    MethodArgumentTypeMismatchException ex) {

        return buildError(
                HttpStatus.BAD_REQUEST,
                "Invalid request parameter format"
        );
    }

    // Handle conflicting assessment operations
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>>
            handleInvalidState(
                    IllegalStateException ex) {

        return buildError(
                HttpStatus.CONFLICT,
                "Conflicting assessment operation"
        );
    }

    // Handle duplicate database records
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>>
            handleDatabaseConflict(
                    DataIntegrityViolationException ex) {

        return buildError(
                HttpStatus.CONFLICT,
                "Database constraint violation"
        );
    }

    // Generate a common error response
    private ResponseEntity<Map<String, Object>>
            buildError(HttpStatus status, String message) {

        Map<String, Object> response = Map.of(
                "status", status.value(),
                "error", status.getReasonPhrase(),
                "message", message
        );

        return ResponseEntity.status(status)
                .body(response);
    }
}