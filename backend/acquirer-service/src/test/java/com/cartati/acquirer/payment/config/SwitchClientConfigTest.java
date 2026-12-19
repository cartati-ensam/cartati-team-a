package com.cartati.acquirer.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.client.RestClient;

class SwitchClientConfigTest {

    @Test
    void defaultSwitchTimeoutIsFiveSecondsInApplicationYml() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties props = yaml.getObject();

        assertThat(props).isNotNull();
        assertThat(props.getProperty("switch.timeout-ms")).isEqualTo("${SWITCH_TIMEOUT_MS:5000}");

        RestClient client = new SwitchClientConfig().switchRestClient("http://localhost:9001", 5000L);
        assertThat(client).isNotNull();
    }
}
