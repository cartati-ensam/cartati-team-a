package com.cartati.acquirer.merchant.messaging;

import com.cartati.acquirer.merchant.config.MerchantMessagingConfig;
import com.cartati.acquirer.merchant.dto.TransactionStatusChangedEvent;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Feeds the merchant transaction list from transaction.status.changed (CFL-105). */
@Component
public class TransactionStatusChangedConsumer {

    private final MerchantTransactionProjectionService projection;

    public TransactionStatusChangedConsumer(MerchantTransactionProjectionService projection) {
        this.projection = projection;
    }

    @RabbitListener(queues = MerchantMessagingConfig.QUEUE)
    public void onMessage(TransactionStatusChangedEvent event) {
        if (event == null || event.eventId() == null || event.transactionId() == null) {
            throw new AmqpRejectAndDontRequeueException("Missing eventId or transactionId; no projection possible");
        }
        if (!MerchantMessagingConfig.ROUTING_KEY.equals(event.eventType())) {
            throw new AmqpRejectAndDontRequeueException("Unexpected eventType on the merchant queue: " + event.eventType());
        }

        // The service is a separate bean: its @Transactional advice really wraps the claim,
        // the timeline insert and the projection update as one atomic unit.
        projection.project(event);
    }
}
