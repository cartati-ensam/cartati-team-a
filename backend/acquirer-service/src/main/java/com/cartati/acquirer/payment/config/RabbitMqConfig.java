package com.cartati.acquirer.payment.config;

import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class RabbitMqConfig {

    public static final String PAYMENTS_EXCHANGE = "payments";
    public static final String TRANSACTION_STATUS_CHANGED_ROUTING_KEY = "transaction.status.changed";

    @Bean
    TopicExchange paymentsExchange() {
        return ExchangeBuilder.topicExchange(PAYMENTS_EXCHANGE).durable(true).build();
    }
}
