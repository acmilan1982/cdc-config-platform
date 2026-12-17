package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.message.BadKafkaMessageException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.ParsedKafkaLog;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 仅统计 parse 调用次数；解析逻辑仍委托生产 KafkaLogMessageParser。
 */
public class A03CountingParser extends KafkaLogMessageParser {

    private final AtomicInteger totalCalls = new AtomicInteger();
    private final AtomicInteger validCalls = new AtomicInteger();
    private final AtomicInteger invalidCalls = new AtomicInteger();

    public A03CountingParser(ObjectMapper objectMapper) {
        super(objectMapper);
    }

    @Override
    public ParsedKafkaLog parse(String value) throws BadKafkaMessageException {
        totalCalls.incrementAndGet();
        try {
            ParsedKafkaLog parsed = super.parse(value);
            validCalls.incrementAndGet();
            return parsed;
        } catch (BadKafkaMessageException e) {
            invalidCalls.incrementAndGet();
            throw e;
        }
    }

    public int getTotalCalls() { return totalCalls.get(); }

    public int getValidCalls() { return validCalls.get(); }

    public int getInvalidCalls() { return invalidCalls.get(); }

    public void reset() {
        totalCalls.set(0);
        validCalls.set(0);
        invalidCalls.set(0);
    }

    public void assertCounts(int expectedTotal, int expectedValid, int expectedInvalid) {
        if (totalCalls.get() != expectedTotal
                || validCalls.get() != expectedValid
                || invalidCalls.get() != expectedInvalid
                || expectedValid + expectedInvalid != expectedTotal) {
            throw new AssertionError("Unexpected parse counts: expected total/valid/invalid="
                    + expectedTotal + "/" + expectedValid + "/" + expectedInvalid
                    + ", actual=" + totalCalls.get() + "/" + validCalls.get() + "/"
                    + invalidCalls.get());
        }
    }
}
