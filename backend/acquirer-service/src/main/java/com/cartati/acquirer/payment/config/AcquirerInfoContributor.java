package com.cartati.acquirer.payment.config;

import java.util.Map;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.stereotype.Component;

@Component
public class AcquirerInfoContributor implements InfoContributor {

    @Override
    public void contribute(Info.Builder builder) {
        builder.withDetail("acquirer", Map.of(
                "module", "payment+merchant",
                "pipelineRevision", "CFL-138-live-demo"));
    }
}
