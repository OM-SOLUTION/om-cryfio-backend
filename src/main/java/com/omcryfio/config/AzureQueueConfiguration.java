package com.omcryfio.config;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.storage.queue.QueueClient;
import com.azure.storage.queue.QueueClientBuilder;
import com.azure.storage.queue.QueueMessageEncoding;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


@Configuration
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class AzureQueueConfiguration {
    @Bean
    public QueueClient verificationRequestsQueueClient(AzureStorageProperties properties) {
        return queueClient(properties, "verification-requests");
    }

    @Bean
    public QueueClient verificationResultsQueueClient(AzureStorageProperties properties) {
        return queueClient(properties, "verification-results");
    }

    @Bean
    public QueueClient verificationResultsPoisonQueueClient(AzureStorageProperties properties) {
        return queueClient(properties, "verification-results-poison");
    }

    private QueueClient queueClient(AzureStorageProperties properties, String queueName) {
        QueueClientBuilder builder = new QueueClientBuilder()
                .endpoint(properties.getQueueEndpoint())
                .queueName(queueName)
                .messageEncoding(QueueMessageEncoding.BASE64);
        if (properties.usesAccountKey()) {
            builder.credential(properties.sharedKeyCredential());
        } else {
            builder.credential(new DefaultAzureCredentialBuilder().build());
        }
        return builder.buildClient();
    }


}
