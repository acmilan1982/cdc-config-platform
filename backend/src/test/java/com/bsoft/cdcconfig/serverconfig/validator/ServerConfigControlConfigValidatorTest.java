package com.bsoft.cdcconfig.serverconfig.validator;

import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerConfigControlConfigValidatorTest {

    private static CdcServerConfig record(String key, String controlType, String rawConfig) {
        CdcServerConfig c = new CdcServerConfig();
        c.setIdServerConfig("001");
        c.setConfigKey(key);
        c.setControlType(controlType);
        c.setControlConfig(rawConfig);
        return c;
    }

    private static List<String> reasons(String key, String controlType, String rawConfig) {
        return ServerConfigControlConfigValidator.validate(record(key, controlType, rawConfig)).getReasons();
    }

    @Test
    void card_validOptions_preservesOrderAllowedFieldsAndIgnoresExtras() {
        String json = "{\"rootExtra\":\"ignored\",\"options\":["
                + "{\"extra\":\"ignored\",\"description\":\"不存储原始消息。\",\"value\":\"NONE\",\"label\":\"NONE\",\"tag\":\"推荐\",\"tagType\":\"success\"},"
                + "{\"label\":\"PLAIN\",\"value\":\"PLAIN\"},"
                + "{\"value\":\"COMPRESS\",\"label\":\"COMPRESS\",\"tagType\":\"info\"}"
                + "]}";
        ServerConfigControlConfigValidator.Result result = ServerConfigControlConfigValidator.validate(
                record("raw-message-storage-strategy", "RADIO", json));

        assertFalse(result.hasReasons());
        Map<String, Object> config = result.getControlConfig();
        assertEquals(1, config.size());
        List<?> options = (List<?>) config.get("options");
        assertEquals(3, options.size());

        Map<?, ?> first = (Map<?, ?>) options.get(0);
        List<String> keys = new ArrayList<>();
        for (Iterator<?> it = first.keySet().iterator(); it.hasNext(); ) {
            keys.add(String.valueOf(it.next()));
        }
        // 保留输入中的字段顺序，仅过滤额外属性
        assertEquals("description", keys.get(0));
        assertEquals("value", keys.get(1));
        assertEquals("label", keys.get(2));
        assertEquals(5, keys.size());
        assertTrue(keys.contains("description"));
        assertTrue(keys.contains("tag"));
        assertTrue(keys.contains("tagType"));
        assertFalse(keys.contains("extra"));
        assertEquals("NONE", first.get("value"));
        assertEquals("success", first.get("tagType"));

        Map<?, ?> second = (Map<?, ?>) options.get(1);
        List<String> secondKeys = new ArrayList<>();
        for (Iterator<?> it = second.keySet().iterator(); it.hasNext(); ) {
            secondKeys.add(String.valueOf(it.next()));
        }
        assertEquals("label", secondKeys.get(0));
        assertEquals("value", secondKeys.get(1));
    }

    @Test
    void card_labelMayDifferFromValue_butMustBeNonBlankString() {
        String json = "{\"options\":[{\"value\":\"DELETE_FLAG\",\"label\":\"保留并标记删除\"}]}";
        ServerConfigControlConfigValidator.Result result = ServerConfigControlConfigValidator.validate(
                record("tableRowDeleteStrategy", "RADIO", json));
        assertFalse(result.hasReasons());
    }

    @Test
    void allTagTypesAllowed_andInvalidOnesRejected() {
        for (String tagType : new String[]{"success", "warning", "danger", "info"}) {
            String json = "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"tag\":\"t\",\"tagType\":\"" + tagType + "\"}]}";
            assertFalse(ServerConfigControlConfigValidator.validate(
                    record("raw-message-storage-strategy", "RADIO", json)).hasReasons());
        }
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"tagType\":\"SUCCESS\"}]}").contains(
                "第 1 个选项的 tagType 不在允许范围内"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"tagType\":123}]}").contains(
                "第 1 个选项的 tagType 必须为字符串"));
    }

    @Test
    void ordinaryControl_nullAllowed_nonNullMustBeObjectAndIsNotOutput() {
        ServerConfigControlConfigValidator.Result nullResult =
                ServerConfigControlConfigValidator.validate(record("server-log-topic-name", "TEXT", null));
        assertFalse(nullResult.hasReasons());
        assertNull(nullResult.getControlConfig());

        ServerConfigControlConfigValidator.Result objectResult =
                ServerConfigControlConfigValidator.validate(record("snapshotBatchSize", "INTEGER", "{\"anything\":1}"));
        assertFalse(objectResult.hasReasons());
        assertNull(objectResult.getControlConfig());

        assertTrue(reasons("snapshotBatchSize", "INTEGER", "{\"anything\":1,").contains("JSON 格式错误"));
        assertTrue(reasons("snapshotBatchSize", "INTEGER", "{\"anything\":1} trailing").contains("JSON 格式错误"));
        assertTrue(reasons("snapshotBatchSize", "INTEGER", "[]").contains("控件配置根节点必须为对象"));
        assertTrue(reasons("snapshotBatchSize", "INTEGER", "\"str\"").contains("控件配置根节点必须为对象"));
        assertTrue(reasons("snapshotBatchSize", "INTEGER", "123").contains("控件配置根节点必须为对象"));
        assertTrue(reasons("snapshotBatchSize", "INTEGER", "null").contains("控件配置根节点必须为对象"));
        assertTrue(reasons("snapshotBatchSize", "INTEGER", "   ").contains("JSON 格式错误"));
    }

    @Test
    void cardMissingBlankAndMalformedDefinitions_rejected() {
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", null).contains("缺少控件定义"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "   ").contains("缺少控件定义"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":[").contains("JSON 格式错误"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":[]} garbage").contains("JSON 格式错误"));
        assertTrue(reasons("raw-message-storage-strategy", "CHECKBOX", "[]").contains("控件配置根节点必须为对象"));
        assertTrue(reasons("raw-message-storage-strategy", "CHECKBOX", "\"NONE\"").contains("控件配置根节点必须为对象"));
        // 严格 JSON 不接受单引号、注释与重复键
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{'options':[]}").contains("JSON 格式错误"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[],\"options\":[]}").contains("JSON 格式错误"));
    }

    @Test
    void cardBlankDefinitions_coverUnicodeAndMixedWhitespace() {
        String[] blanks = {null, "", " ", "\t", "　", " ", " \t　  "};
        for (String controlType : new String[]{"RADIO", "CHECKBOX"}) {
            for (String blank : blanks) {
                List<String> reasons = reasons("raw-message-storage-strategy", controlType, blank);
                assertEquals(Collections.singletonList("缺少控件定义"), reasons,
                        "type=" + controlType + ", raw=" + String.valueOf(blank));
            }
        }
    }

    @Test
    void ordinaryControl_nonNullBlankText_notTreatedAsMissingDefinition() {
        String[] blanks = {"", " ", "\t", "　", " ", " \t　  "};
        for (String controlType : new String[]{"TEXT", "INTEGER", "SWITCH"}) {
            for (String blank : blanks) {
                List<String> reasons = reasons("auto-create-table", controlType, blank);
                assertTrue(reasons.contains("JSON 格式错误"),
                        "type=" + controlType + ", raw=" + String.valueOf(blank) + ", reasons=" + reasons);
                assertFalse(reasons.contains("缺少控件定义"));
            }
        }
    }

    @Test
    void optionValueAndLabel_unicodeWhitespace_blankErrorsAreExplicit() {
        // JSON 字面量中的空白片段：制表符使用转义，U+3000/U+00A0 作为直接字符
        String[] jsonBlanks = {" ", "\\t", "　", " ", " \\t　  "};
        for (String blank : jsonBlanks) {
            List<String> valueReasons = reasons("raw-message-storage-strategy", "RADIO",
                    "{\"options\":[{\"value\":\"" + blank + "\",\"label\":\"NONE\"}]}");
            assertEquals(Collections.singletonList("第 1 个选项的 value 必须为非空白字符串"),
                    valueReasons, "value=" + blank);
            assertFalse(valueReasons.contains("第 1 个选项的 value 超出允许值域"));

            List<String> labelReasons = reasons("raw-message-storage-strategy", "RADIO",
                    "{\"options\":[{\"value\":\"NONE\",\"label\":\"" + blank + "\"}]}");
            assertEquals(Collections.singletonList("第 1 个选项的 label 必须为非空白字符串"),
                    labelReasons, "label=" + blank);
        }
    }

    @Test
    void optionTextWithWhitespace_preservedWithoutTrimming() {
        String label = "  保留　文案  ";
        String description = " 说明 文本 ";
        String tag = " 推荐 ";
        String json = "{\"options\":[{\"value\":\"NONE\",\"label\":\"" + label + "\","
                + "\"description\":\"" + description + "\",\"tag\":\"" + tag + "\"}]}";
        ServerConfigControlConfigValidator.Result result = ServerConfigControlConfigValidator.validate(
                record("raw-message-storage-strategy", "RADIO", json));
        assertFalse(result.hasReasons());
        List<?> options = (List<?>) result.getControlConfig().get("options");
        Map<?, ?> first = (Map<?, ?>) options.get(0);
        assertEquals("NONE", first.get("value"));
        assertEquals(label, first.get("label"));
        assertEquals(description, first.get("description"));
        assertEquals(tag, first.get("tag"));
    }

    @Test
    void cardOptionsStructureErrors_coverAllTypes() {
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{}").contains("缺少 options 数组"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":null}").contains("options 必须为数组"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":{}}").contains("options 必须为数组"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":\"NONE\"}").contains("options 必须为数组"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":[]}").contains("options 不能为空数组"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":[null]}").contains(
                "第 1 个选项必须为对象"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":[123]}").contains(
                "第 1 个选项必须为对象"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO", "{\"options\":[[\"NONE\"]]}").contains(
                "第 1 个选项必须为对象"));
    }

    @Test
    void cardOptionFieldErrors_coverMissingBlankWrongTypeDuplicateDomain() {
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"label\":\"NONE\"}]}").contains("第 1 个选项缺少 value"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"\",\"label\":\"NONE\"}]}").contains("第 1 个选项的 value 必须为非空白字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"  \",\"label\":\"NONE\"}]}").contains("第 1 个选项的 value 必须为非空白字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":1,\"label\":\"NONE\"}]}").contains("第 1 个选项的 value 必须为非空白字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":true,\"label\":\"NONE\"}]}").contains("第 1 个选项的 value 必须为非空白字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":null,\"label\":\"NONE\"}]}").contains("第 1 个选项的 value 必须为非空白字符串"));

        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\"}]}").contains("第 1 个选项缺少 label"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"  \"}]}").contains(
                "第 1 个选项的 label 必须为非空白字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":12}]}").contains(
                "第 1 个选项的 label 必须为非空白字符串"));

        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"description\":1}]}").contains(
                "第 1 个选项的 description 必须为字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"tag\":false}]}").contains(
                "第 1 个选项的 tag 必须为字符串"));
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"description\":null}]}").contains(
                "第 1 个选项的 description 必须为字符串"));

        // 重复 value（精确匹配）
        assertTrue(reasons("unknown-key", "RADIO",
                "{\"options\":[{\"value\":\"X\",\"label\":\"X\"},{\"value\":\"X\",\"label\":\"Y\"}]}").contains(
                "第 2 个选项的 value 重复"));
        // 大小写不同不算重复
        assertTrue(reasons("unknown-key", "RADIO",
                "{\"options\":[{\"value\":\"X\",\"label\":\"X\"},{\"value\":\"x\",\"label\":\"Y\"}]}").isEmpty());

        // 三个卡片 Key 的值域
        assertTrue(reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":[{\"value\":\"none\",\"label\":\"NONE\"}]}").contains("第 1 个选项的 value 超出允许值域"));
        assertTrue(reasons("tableRowDeleteStrategy", "RADIO",
                "{\"options\":[{\"value\":\"TRUNCATE\",\"label\":\"X\"}]}").contains("第 1 个选项的 value 超出允许值域"));
        assertTrue(reasons("realtime-batch-enabled-database-types", "CHECKBOX",
                "{\"options\":[{\"value\":\"postgres\",\"label\":\"X\"}]}").contains("第 1 个选项的 value 超出允许值域"));

        ServerConfigControlConfigValidator.Result checkbox =
                ServerConfigControlConfigValidator.validate(record("realtime-batch-enabled-database-types", "CHECKBOX",
                        "{\"options\":[{\"value\":\"mysql\",\"label\":\"使用 HTTP Stream Load 批量写入数据。\"},"
                                + "{\"value\":\"doris\",\"label\":\"使用 HTTP Stream Load 批量写入数据。\"}]}"));
        assertFalse(checkbox.hasReasons());
        List<?> options = (List<?>) checkbox.getControlConfig().get("options");
        assertEquals("mysql", ((Map<?, ?>) options.get(0)).get("value"));
        assertEquals("doris", ((Map<?, ?>) options.get(1)).get("value"));
    }

    @Test
    void sameItemMultipleReasons_aggregatedInOneResult() {
        List<String> reasons = reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":["
                        + "{\"value\":\"NONE\",\"label\":\"NONE\"},"
                        + "{\"value\":\"BOGUS\"},"
                        + "{\"value\":\"NONE\",\"label\":\"NONE\"}"
                        + "]}");
        assertTrue(reasons.contains("第 2 个选项缺少 label"));
        assertTrue(reasons.contains("第 2 个选项的 value 超出允许值域"));
        assertTrue(reasons.contains("第 3 个选项的 value 重复"));
        assertEquals(3, reasons.size());
    }

    @Test
    void parentLevelFailure_onlyReportsThatLayer() {
        List<String> reasons = reasons("raw-message-storage-strategy", "RADIO",
                "{\"options\":{\"value\":\"\",\"label\":\"\"}}");
        assertEquals(1, reasons.size());
        assertEquals("options 必须为数组", reasons.get(0));

        List<String> rootReasons = reasons("raw-message-storage-strategy", "RADIO", "[{\"options\":[]}]");
        assertEquals(1, rootReasons.size());
        assertEquals("控件配置根节点必须为对象", rootReasons.get(0));
    }

    @Test
    void unknownOrMissingControlType_treatedAsOrdinaryNotCard() {
        // 未知控件类型：非卡片，NULL 允许且不输出 controlConfig
        ServerConfigControlConfigValidator.Result unknown =
                ServerConfigControlConfigValidator.validate(record("auto-create-table", "radio", null));
        assertFalse(unknown.hasReasons());
        assertNull(unknown.getControlConfig());
        // 未知类型但非空配置也必须为合法 JSON 对象
        assertTrue(reasons("auto-create-table", "radio", "{").contains("JSON 格式错误"));
        assertTrue(reasons("auto-create-table", null, "[]").contains("控件配置根节点必须为对象"));
    }
}
