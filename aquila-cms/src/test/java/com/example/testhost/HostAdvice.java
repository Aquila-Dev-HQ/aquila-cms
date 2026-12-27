package com.example.testhost;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * A typical host "catch everything" error handler at default order. Without care it would answer for the CMS
 * controllers' exceptions too, because advice beans apply to every controller unless scoped.
 */
@RestControllerAdvice
public class HostAdvice {

    @ExceptionHandler(Exception.class)
    ResponseEntity<String> any(Exception e) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("HOST-ADVICE");
    }
}
