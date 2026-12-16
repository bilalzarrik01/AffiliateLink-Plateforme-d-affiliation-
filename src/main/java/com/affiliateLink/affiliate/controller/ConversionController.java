package com.affiliatelink.affiliate.controller;

import java.security.Principal;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.affiliatelink.affiliate.dto.ConversionRequest;
import com.affiliatelink.affiliate.dto.ConversionResponse;
import com.affiliatelink.affiliate.service.ConversionService;
import com.affiliatelink.affiliate.service.ConversionService.Declaration;

import jakarta.validation.Valid;

@RestController
public class ConversionController {

    private final ConversionService conversions;

    public ConversionController(ConversionService conversions) {
        this.conversions = conversions;
    }

    @PostMapping({"/api/v1/postbacks", "/api/conversions/postback"})
    public ResponseEntity<ConversionResponse> postback(@Valid @RequestBody ConversionRequest request,
            Principal advertiser) {
        Declaration declaration = conversions.declareConversion(Long.valueOf(advertiser.getName()), request);
        HttpStatus status = declaration.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(declaration.conversion());
    }

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail handleConversionError(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleMalformedRequest() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
    }
}
