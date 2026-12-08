package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 生产环境消费者工厂：按传入属性创建真实 KafkaConsumer。
 */
@Component
public class DefaultKafkaConsumerFactory implements KafkaConsumerFactory {

    @Override
    public Consumer<String, String> create(Map<String, Object> configs) {
        return new KafkaConsumer<>(configs);
    }
}
