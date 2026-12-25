package com.affiliatelink.security.postback;

import java.security.Principal;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PostbackTokenController {
    private final PostbackTokenService tokens;

    public PostbackTokenController(PostbackTokenService tokens) {
        this.tokens = tokens;
    }

    @PostMapping("/api/advertisers/me/postback-tokens")
    public ResponseEntity<PostbackTokenService.IssuedToken> issue(Principal advertiser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(tokens.issue(Long.valueOf(advertiser.getName())));
    }
}
