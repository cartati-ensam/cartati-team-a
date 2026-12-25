package com.cartati.acquirer.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.info.Info;

class AcquirerInfoContributorTest {

    @Test
    void contributesAcquirerPipelineRevision() {
        Info.Builder builder = new Info.Builder();
        new AcquirerInfoContributor().contribute(builder);

        Info info = builder.build();
        @SuppressWarnings("unchecked")
        Map<String, Object> acquirer = (Map<String, Object>) info.getDetails().get("acquirer");
        assertThat(acquirer).containsEntry("module", "payment+merchant");
        assertThat(acquirer).containsEntry("pipelineRevision", "CFL-138-live-demo");
    }
}
