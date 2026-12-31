package com.bsoft.cdcconfig.monitor.zookeeper.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class NodeDataParser {

    private static final Logger log = LoggerFactory.getLogger(NodeDataParser.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public boolean hasContent(String data) {
        return data != null && !data.trim().isEmpty();
    }

    public JsonNode parseJson(String data) {
        if (!hasContent(data)) {
            return null;
        }
        try {
            return MAPPER.readTree(data);
        } catch (Exception e) {
            log.warn("Failed to parse JSON data", e);
            return null;
        }
    }

    public String getTextField(JsonNode node, String fieldName) {
        if (node == null || !node.isObject() || !node.has(fieldName)) {
            return null;
        }
        JsonNode value = node.get(fieldName);
        if (value == null || value.isNull() || value.isMissingNode() || !value.isValueNode()) {
            return null;
        }
        String text = value.asText();
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        return text;
    }
}
