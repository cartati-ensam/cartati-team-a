package com.cartati.acquirer.shared;

import com.cartati.common.logging.TransactionIdMdcFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LoggingConfig {

    @Bean
    TransactionIdMdcFilter transactionIdMdcFilter() {
        return new TransactionIdMdcFilter();
    }
}
