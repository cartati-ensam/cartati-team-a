package com.cartati.acquirer.payment.messaging;

import com.cartati.acquirer.payment.config.RabbitMqConfig;
import com.cartati.acquirer.payment.domain.OutboxEvent;
import com.cartati.acquirer.payment.repository.OutboxEventRepository;
import com.cartati.common.logging.TransactionMdc;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "acquirer.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;

    public OutboxPublisher(OutboxEventRepository outboxRepository, RabbitTemplate rabbitTemplate) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Scheduled(fixedDelayString = "${acquirer.outbox.poll-delay-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> pending = outboxRepository.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc();
        for (OutboxEvent event : pending) {
            try (var ignored = TransactionMdc.open(event.getAggregateId())) {
                MessageProperties props = new MessageProperties();
                props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                props.setContentEncoding(StandardCharsets.UTF_8.name());
                props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                props.setHeader("x-correlation-id", event.getAggregateId().toString());

                Message message = new Message(event.getPayload().getBytes(StandardCharsets.UTF_8), props);
                rabbitTemplate.send(RabbitMqConfig.PAYMENTS_EXCHANGE, event.getEventType(), message);

                event.markPublished(Instant.now());
                outboxRepository.save(event);
                log.info("Published outbox event id={} type={}", event.getId(), event.getEventType());
            }
        }
    }
}
