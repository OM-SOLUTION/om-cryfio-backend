package com.omcryfio.config;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.storage.queue.QueueClientBuilder;
import com.azure.storage.queue.QueueMessageEncoding;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import com.azure.storage.queue.QueueClient;


@Configuration
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class AzureQueueConfiguration {
    @Bean
    public QueueClient verificationRequestsQueueClient(AzureStorageProperties properties){
        return new QueueClientBuilder()
                .endpoint(properties.getQueueEndpoint())
                .queueName("verification-requests")
                .credential(new DefaultAzureCredentialBuilder().build())
                .messageEncoding(QueueMessageEncoding.BASE64)
                .buildClient();
    }

    @Bean
    public QueueClient verificationResultsQueueClient(AzureStorageProperties properties){
        return new QueueClientBuilder()
                .endpoint(properties.getQueueEndpoint())
                .queueName("verification-results")
                .credential(new DefaultAzureCredentialBuilder().build())
                .messageEncoding(QueueMessageEncoding.BASE64)
                .buildClient();
    }

    @Bean
    public QueueClient verificationResultsPoisonQueueClient(AzureStorageProperties properties){
        return new QueueClientBuilder()
                .endpoint(properties.getQueueEndpoint())
                .queueName("verification-results-poison")
                .credential(new DefaultAzureCredentialBuilder().build())
                .messageEncoding(QueueMessageEncoding.BASE64)
                .buildClient();
    }


}
