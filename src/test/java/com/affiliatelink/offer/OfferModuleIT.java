package com.affiliatelink.offer;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;

import com.affiliatelink.AffiliatelinkApplication;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:offer-module-test;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.docker.compose.enabled=false"
})
class OfferModuleIT {

    @Test
    void verifiesApplicationModuleBoundaries() {
        ApplicationModules.of(AffiliatelinkApplication.class).verify();
    }
}
