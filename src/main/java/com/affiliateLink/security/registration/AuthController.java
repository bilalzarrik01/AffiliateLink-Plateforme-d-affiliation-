package com.affiliatelink.security.registration;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
class AuthController {

//    static final String REGISTER_ADVERTISER = "/api/auth/register/advertiser";
//    static final String REGISTER_PUBLISHER = "/api/auth/register/publisher";

    private final AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/api/auth/register/advertiser")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerAdvertiser(@Valid @RequestBody RegisterAdvertiserRequest request) {
        return authService.registerAdvertiser(request);
    }

    @PostMapping("/api/auth/register/publisher")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerPublisher(@Valid @RequestBody RegisterPublisherRequest request) {
        return authService.registerPublisher(request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail malformedRegistration() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
    }
}
