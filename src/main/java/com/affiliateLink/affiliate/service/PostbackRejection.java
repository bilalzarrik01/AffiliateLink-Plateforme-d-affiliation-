package com.affiliatelink.affiliate.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class PostbackRejection extends ResponseStatusException {

    enum Reason {
        CLIC_INCONNU, AUTRE_MARQUE, FENETRE_DEPASSEE, TYPE_INCOMPATIBLE, BUDGET_EPUISE, AUCUNE
    }

    private final Reason reason;

    PostbackRejection(HttpStatus status, Reason reason, String detail) {
        super(status, detail);
        this.reason = reason;
    }

    Reason reason() {
        return reason;
    }
}
