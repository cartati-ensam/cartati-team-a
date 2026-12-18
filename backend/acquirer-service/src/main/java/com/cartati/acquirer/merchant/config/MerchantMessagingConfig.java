package com.cartati.acquirer.merchant.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** RabbitMQ side of the merchant module: its own queue, DLQ and bounded retries (CFL-105). */
@Configuration
public class MerchantMessagingConfig {

    public static final String QUEUE = "acquirer-service.transaction.status.changed";
    public static final String DLX = "cartati.dlx";
    public static final String DLQ = QUEUE + ".dlq";
    public static final String ROUTING_KEY = "transaction.status.changed";
    public static final int MAX_ATTEMPTS = 3;

    @Bean
    Jackson2JsonMessageConverter merchantMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    @Bean
    TopicExchange cartatiDeadLetterExchange() {
        return ExchangeBuilder.topicExchange(DLX).durable(true).build();
    }

    @Bean
    Queue merchantTransactionStatusQueue() {
        return QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", QUEUE)
                .build();
    }

    @Bean
    Queue merchantTransactionStatusDlq() {
        return QueueBuilder.durable(DLQ).build();
    }

    @Bean
    Binding merchantTransactionStatusDlqBinding() {
        return BindingBuilder.bind(merchantTransactionStatusDlq())
                .to(cartatiDeadLetterExchange())
                .with(QUEUE);
    }

    @Bean
    Binding merchantTransactionStatusBinding(TopicExchange paymentsExchange) {
        return BindingBuilder.bind(merchantTransactionStatusQueue())
                .to(paymentsExchange)
                .with(ROUTING_KEY);
    }

    /**
     * Three attempts, then reject without requeue: the queue's DLX moves the message to
     * {@link #DLQ} so a failed projection can be inspected and replayed by hand.
     */
    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory, MessageConverter messageConverter,
            @Value("${acquirer.merchant.listener.auto-startup:true}") boolean autoStartup) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(messageConverter);
        factory.setAutoStartup(autoStartup);
        factory.setAcknowledgeMode(AcknowledgeMode.AUTO);
        factory.setConcurrentConsumers(1);
        factory.setMaxConcurrentConsumers(1);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .maxAttempts(MAX_ATTEMPTS)
                .backOffOptions(1000L, 2.0, 5000L)
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build());
        return factory;
    }
}
