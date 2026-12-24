package com.bsoft.cdcconfig.serverconfig.validator;

import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.enums.ServerConfigControlType;
import com.bsoft.cdcconfig.serverconfig.util.ServerConfigBlank;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 控件定义严格校验（API.md §12.1-12.2、设计 §20.1）。
 * 每次查询对全部记录（含只读及未选中分类）执行，逐项收集可定位的中文原因；
 * 父节点无法解析时仅报告该层，不继续向下检查。
 */
public final class ServerConfigControlConfigValidator {

    private static final JsonFactory JSON_FACTORY =
            new JsonFactory().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper(JSON_FACTORY);

    private static final Set<String> OPTION_FIELDS = new HashSet<>(
            Arrays.asList("value", "label", "description", "tag", "tagType"));
    private static final Set<String> TAG_TYPES = new HashSet<>(
            Arrays.asList("success", "warning", "danger", "info"));
    private static final Set<String> RAW_MESSAGE_DOMAIN = new LinkedHashSet<>(
            Arrays.asList("NONE", "PLAIN", "COMPRESS"));
    private static final Set<String> TABLE_DELETE_DOMAIN = new LinkedHashSet<>(
            Arrays.asList("DELETE", "DELETE_FLAG"));
    private static final Set<String> DB_TYPE_DOMAIN = new LinkedHashSet<>(
            Arrays.asList("doris", "oracle", "mysql"));

    private ServerConfigControlConfigValidator() {
    }

    public static Result validate(CdcServerConfig record) {
        if (record == null) {
            return new Result(Collections.singletonList("缺少配置记录"), null);
        }
        String controlType = record.getControlType();
        boolean card = ServerConfigControlType.isCardValue(controlType);
        String rawConfig = record.getControlConfig();

        if (card) {
            if (ServerConfigBlank.isBlank(rawConfig)) {
                return failure("缺少控件定义");
            }
        } else if (rawConfig == null) {
            return new Result(Collections.<String>emptyList(), null);
        }

        JsonNode root;
        try {
            root = parseStrict(rawConfig);
        } catch (Exception e) {
            return failure("JSON 格式错误");
        }
        if (root == null) {
            return failure("JSON 格式错误");
        }
        if (!root.isObject()) {
            return failure("控件配置根节点必须为对象");
        }
        if (!card) {
            return new Result(Collections.<String>emptyList(), null);
        }

        JsonNode optionsNode = root.get("options");
        if (optionsNode == null) {
            return failure("缺少 options 数组");
        }
        if (!optionsNode.isArray()) {
            return failure("options 必须为数组");
        }
        if (optionsNode.size() == 0) {
            return failure("options 不能为空数组");
        }

        List<String> reasons = new ArrayList<>();
        List<Map<String, Object>> normalizedOptions = new ArrayList<>();
        Set<String> seenValues = new LinkedHashSet<>();
        Set<String> domain = domainFor(record.getConfigKey());

        for (int i = 0; i < optionsNode.size(); i++) {
            int index = i + 1;
            JsonNode option = optionsNode.get(i);
            if (!option.isObject()) {
                reasons.add("第 " + index + " 个选项必须为对象");
                continue;
            }
            String value = validateValue(option, index, reasons);
            validateLabel(option, index, reasons);
            validateOptionalText(option, "description", index, reasons);
            validateOptionalText(option, "tag", index, reasons);
            validateTagType(option, index, reasons);

            if (value != null) {
                if (!seenValues.add(value)) {
                    reasons.add("第 " + index + " 个选项的 value 重复");
                }
                if (domain != null && !domain.contains(value)) {
                    reasons.add("第 " + index + " 个选项的 value 超出允许值域");
                }
            }
            normalizedOptions.add(copyAllowedOptionFields(option));
        }

        if (!reasons.isEmpty()) {
            return new Result(reasons, null);
        }
        Map<String, Object> controlConfig = new LinkedHashMap<>();
        controlConfig.put("options", normalizedOptions);
        return new Result(Collections.<String>emptyList(), controlConfig);
    }

    private static String validateValue(JsonNode option, int index, List<String> reasons) {
        JsonNode valueNode = option.get("value");
        if (valueNode == null) {
            reasons.add("第 " + index + " 个选项缺少 value");
            return null;
        }
        if (!valueNode.isTextual() || ServerConfigBlank.isBlank(valueNode.asText())) {
            reasons.add("第 " + index + " 个选项的 value 必须为非空白字符串");
            return null;
        }
        return valueNode.asText();
    }

    private static void validateLabel(JsonNode option, int index, List<String> reasons) {
        JsonNode labelNode = option.get("label");
        if (labelNode == null) {
            reasons.add("第 " + index + " 个选项缺少 label");
            return;
        }
        if (!labelNode.isTextual() || ServerConfigBlank.isBlank(labelNode.asText())) {
            reasons.add("第 " + index + " 个选项的 label 必须为非空白字符串");
        }
    }

    private static void validateOptionalText(JsonNode option, String field, int index,
                                             List<String> reasons) {
        JsonNode node = option.get(field);
        if (node == null) {
            return;
        }
        if (!node.isTextual()) {
            reasons.add("第 " + index + " 个选项的 " + field + " 必须为字符串");
        }
    }

    private static void validateTagType(JsonNode option, int index, List<String> reasons) {
        JsonNode tagTypeNode = option.get("tagType");
        if (tagTypeNode == null) {
            return;
        }
        if (!tagTypeNode.isTextual()) {
            reasons.add("第 " + index + " 个选项的 tagType 必须为字符串");
            return;
        }
        if (!TAG_TYPES.contains(tagTypeNode.asText())) {
            reasons.add("第 " + index + " 个选项的 tagType 不在允许范围内");
        }
    }

    private static Map<String, Object> copyAllowedOptionFields(JsonNode option) {
        Map<String, Object> copy = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = option.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            if (OPTION_FIELDS.contains(entry.getKey())) {
                copy.put(entry.getKey(), entry.getValue().asText());
            }
        }
        return copy;
    }

    private static Set<String> domainFor(String configKey) {
        if ("raw-message-storage-strategy".equals(configKey)) {
            return RAW_MESSAGE_DOMAIN;
        }
        if ("tableRowDeleteStrategy".equals(configKey)) {
            return TABLE_DELETE_DOMAIN;
        }
        if ("realtime-batch-enabled-database-types".equals(configKey)) {
            return DB_TYPE_DOMAIN;
        }
        return null;
    }

    private static JsonNode parseStrict(String json) throws Exception {
        try (JsonParser parser = JSON_FACTORY.createParser(json)) {
            JsonToken first = parser.nextToken();
            if (first == null) {
                return null;
            }
            JsonNode node = JSON_MAPPER.readTree(parser);
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("trailing token");
            }
            return node;
        }
    }

    private static Result failure(String reason) {
        return new Result(Collections.singletonList(reason), null);
    }

    public static final class Result {

        private final List<String> reasons;
        private final Map<String, Object> controlConfig;

        private Result(List<String> reasons, Map<String, Object> controlConfig) {
            this.reasons = reasons;
            this.controlConfig = controlConfig;
        }

        public List<String> getReasons() {
            return reasons;
        }

        public Map<String, Object> getControlConfig() {
            return controlConfig;
        }

        public boolean hasReasons() {
            return !reasons.isEmpty();
        }
    }
}
