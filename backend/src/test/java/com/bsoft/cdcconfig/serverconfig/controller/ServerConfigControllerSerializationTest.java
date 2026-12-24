package com.bsoft.cdcconfig.serverconfig.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.bsoft.cdcconfig.common.exception.GlobalExceptionHandler;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServer;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfigCategory;
import com.bsoft.cdcconfig.serverconfig.exception.ServerConfigExceptionHandler;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigCategoryMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerMapper;
import com.bsoft.cdcconfig.serverconfig.service.impl.ServerConfigServiceImpl;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 真实控制器 + 真实 Service/Validator/Converter + Jackson 序列化链路（不启动 Spring 容器与外部资源）。
 * 覆盖 API.md §12.1–12.3 的响应结构、40212 错误体、脱敏、重试恢复与普通错误路径。
 */
class ServerConfigControllerSerializationTest {

    private CdcServerMapper serverMapper;
    private CdcServerConfigMapper configMapper;
    private CdcServerConfigCategoryMapper categoryMapper;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        GlobalConfigUtils.setGlobalConfig(configuration, GlobalConfigUtils.defaults());
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServer.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServerConfig.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServerConfigCategory.class);
    }

    @BeforeEach
    void setUp() {
        serverMapper = mock(CdcServerMapper.class);
        configMapper = mock(CdcServerConfigMapper.class);
        categoryMapper = mock(CdcServerConfigCategoryMapper.class);
        ServerConfigController controller = new ServerConfigController(
                new ServerConfigServiceImpl(serverMapper, configMapper, categoryMapper));
        objectMapper = new ObjectMapper();
        objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ServerConfigExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    private static CdcServer server(String id) {
        CdcServer s = new CdcServer();
        s.setServerId(id);
        return s;
    }

    private static CdcServerConfigCategory category(String id, String name, Integer sortNo) {
        CdcServerConfigCategory c = new CdcServerConfigCategory();
        c.setCategoryId(id);
        c.setCategoryName(name);
        c.setSortNo(sortNo);
        return c;
    }

    private static CdcServerConfig record(String id, String key, String value, String editable,
                                          String controlType, String controlConfig) {
        CdcServerConfig c = new CdcServerConfig();
        c.setIdServerConfig(id);
        c.setServerId("S1");
        c.setConfigKey(key);
        c.setConfigValue(value);
        c.setIsEditable(editable);
        c.setControlType(controlType);
        c.setControlConfig(controlConfig);
        return c;
    }

    private static CdcServerConfig named(CdcServerConfig record, String configName) {
        record.setConfigName(configName);
        return record;
    }

    private static String optionsJson(String... optionObjects) {
        return "{\"options\":[" + String.join(",", optionObjects) + "]}";
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        Iterator<String> it = node.fieldNames();
        while (it.hasNext()) {
            names.add(it.next());
        }
        return names;
    }

    @Test
    void get_success_realSerializationOfCategoriesItemsAndValidatedControlConfig() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(categoryMapper.selectList(any())).thenReturn(Arrays.asList(
                category("DDL", "表结构自动化", 40),
                category("PERFORMANCE", "快照与写入性能", 20)));

        CdcServerConfig topic = record("001", "server-log-topic-name", "topic-a", "0", "TEXT", null);
        topic.setConfigDesc("日志主题");
        topic.setControlConfig("{\"ignored\":true}");

        CdcServerConfig snapshot = record("002", "snapshotBatchSize", "600", "1", "INTEGER", null);
        snapshot.setConfigDesc("快照批量");
        snapshot.setCategoryId("PERFORMANCE");
        snapshot.setConfigName("全量快照每批次处理的记录数");
        snapshot.setSortNo(10);

        CdcServerConfig radio = record("004", "raw-message-storage-strategy", "NONE", "1", "RADIO",
                optionsJson(
                        "{\"extra\":\"drop\",\"description\":\"不存储原始消息。\",\"value\":\"NONE\",\"label\":\"NONE\",\"tag\":\"推荐\",\"tagType\":\"success\"}",
                        "{\"label\":\"PLAIN\",\"value\":\"PLAIN\"}",
                        "{\"value\":\"COMPRESS\",\"label\":\"COMPRESS\",\"tagType\":\"info\"}"));
        radio.setConfigDesc("Kafka 原始消息存储策略");
        radio.setCategoryId("MISSING_CATEGORY");
        radio.setConfigName("Kafka 原始消息存储策略");
        radio.setSortNo(20);

        CdcServerConfig unknownKey = record("005", "unknown-key", "X", "1", "RADIO",
                optionsJson("{\"value\":\"X\",\"label\":\"X\"}"));
        CdcServerConfig mismatch = record("006", "auto-create-table", "true", "1", "TEXT", null);

        when(configMapper.selectList(any())).thenReturn(Arrays.asList(topic, snapshot, radio, unknownKey, mismatch));

        MvcResult result = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.data.serverId").value("S1"))
                .andExpect(jsonPath("$.data.configCount").value(5))
                .andExpect(jsonPath("$.data.categories.length()").value(2))
                .andExpect(jsonPath("$.data.categories[0].categoryId").value("DDL"))
                .andExpect(jsonPath("$.data.categories[0].categoryName").value("表结构自动化"))
                .andExpect(jsonPath("$.data.categories[0].sortNo").value(40))
                .andExpect(jsonPath("$.data.categories[1].categoryId").value("PERFORMANCE"))
                .andExpect(jsonPath("$.data.categories[1].sortNo").value(20))
                .andExpect(jsonPath("$.data.items[0].idServerConfig").value("001"))
                .andExpect(jsonPath("$.data.items[0].configKey").value("server-log-topic-name"))
                .andExpect(jsonPath("$.data.items[0].configDesc").value("日志主题"))
                .andExpect(jsonPath("$.data.items[0].configValue").value("topic-a"))
                .andExpect(jsonPath("$.data.items[0].editable").value(false))
                .andExpect(jsonPath("$.data.items[0].controlType").value("TEXT"))
                .andExpect(jsonPath("$.data.items[0].categoryId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].configName").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].sortNo").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].controlConfig").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].isEditable").doesNotExist())
                .andExpect(jsonPath("$.data.items[1].configValue").value("600"))
                .andExpect(jsonPath("$.data.items[1].editable").value(true))
                .andExpect(jsonPath("$.data.items[1].categoryId").value("PERFORMANCE"))
                .andExpect(jsonPath("$.data.items[1].configName").value("全量快照每批次处理的记录数"))
                .andExpect(jsonPath("$.data.items[1].sortNo").value(10))
                .andExpect(jsonPath("$.data.items[1].controlType").value("INTEGER"))
                .andExpect(jsonPath("$.data.items[1].controlConfig").doesNotExist())
                .andExpect(jsonPath("$.data.items[2].editable").value(true))
                .andExpect(jsonPath("$.data.items[2].categoryId").value("MISSING_CATEGORY"))
                .andExpect(jsonPath("$.data.items[2].controlType").value("RADIO"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options.length()").value(3))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[0].value").value("NONE"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[0].label").value("NONE"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[0].description")
                        .value("不存储原始消息。"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[0].tag").value("推荐"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[0].tagType").value("success"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[0].extra").doesNotExist())
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[1].label").value("PLAIN"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[1].value").value("PLAIN"))
                .andExpect(jsonPath("$.data.items[2].controlConfig.options[2].value").value("COMPRESS"))
                .andExpect(jsonPath("$.data.items[3].editable").value(false))
                .andExpect(jsonPath("$.data.items[4].editable").value(false))
                .andReturn();

        String body = body(result);
        JsonNode items = objectMapper.readTree(body).get("data").get("items");
        assertFalse(items.get(0).has("isEditable"));
        assertFalse(items.get(0).has("IS_EDITABLE"));
        assertFalse(items.get(0).has("controlConfig"));
        assertFalse(items.get(2).has("isEditable"));
        assertTrue(items.get(2).get("controlConfig").isObject());
        assertFalse(items.get(2).get("controlConfig").get("options").get(0).has("extra"));
        // 普通控件的库中定义不下发，也不泄漏原始 JSON 字符串
        assertFalse(body.contains("ignored"));
        assertFalse(body.contains("{\\\"options\\\""));

        verify(serverMapper, times(1)).selectList(any());
        verify(configMapper, times(1)).selectList(any());
        verify(categoryMapper, times(1)).selectList(any());
        verify(configMapper, never()).selectById(any());
    }

    @Test
    void get_definitionErrors_realSerialized40212_coversAllErrorTypesAndNoLeak() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(categoryMapper.selectList(any())).thenReturn(Collections.emptyList());

        List<CdcServerConfig> records = new ArrayList<>();
        CdcServerConfig r1 = record("001", "server-log-topic-name", "SECRET_VALUE_001", "0", "TEXT", "{");
        r1.setConfigName("只读坏定义");
        r1.setConfigDesc("原始说明");
        records.add(r1);
        CdcServerConfig r2 = record("002", "server-log-topic-name", "SECRET_VALUE_002", "0", "TEXT", "[]");
        r2.setConfigName("   ");
        r2.setConfigDesc("说明回退");
        records.add(r2);
        CdcServerConfig r3 = record("003", "custom-key", "SECRET_VALUE_003", "0", "TEXT", "{\"a\":1} trailing");
        r3.setConfigName(null);
        r3.setConfigDesc(" ");
        records.add(r3);
        CdcServerConfig r4 = record("004", null, "SECRET_VALUE_004", "0", "TEXT", "null");
        r4.setConfigName(null);
        r4.setConfigDesc(null);
        records.add(r4);
        records.add(named(record("005", "raw-message-storage-strategy", "SECRET_VALUE_005",
                "1", "RADIO", null), "配置005"));
        records.add(named(record("006", "realtime-batch-enabled-database-types", "SECRET_VALUE_006",
                "1", "CHECKBOX", "   "), "配置006"));
        records.add(named(record("007", "raw-message-storage-strategy", "SECRET_VALUE_007",
                "1", "RADIO", "{\"options\":[],\"options\":[]}"), "配置007"));
        records.add(named(record("008", "raw-message-storage-strategy", "SECRET_VALUE_008",
                "1", "RADIO", "{}"), "配置008"));
        records.add(named(record("009", "raw-message-storage-strategy", "SECRET_VALUE_009",
                "1", "RADIO", "{\"options\":{\"value\":\"\"}}"), "配置009"));
        records.add(named(record("010", "raw-message-storage-strategy", "SECRET_VALUE_010",
                "1", "RADIO", "{\"options\":[]}"), "配置010"));
        records.add(named(record("011", "realtime-batch-enabled-database-types", "SECRET_VALUE_011",
                "1", "CHECKBOX", "{\"options\":[null]}"), "配置011"));
        records.add(named(record("012", "raw-message-storage-strategy", "SECRET_VALUE_012",
                "1", "RADIO", "{\"options\":[{\"label\":\"NONE\"}]}"), "配置012"));
        records.add(named(record("013", "raw-message-storage-strategy", "SECRET_VALUE_013",
                "1", "RADIO", "{\"options\":[{\"value\":\"  \",\"label\":\"NONE\"}]}"), "配置013"));
        records.add(named(record("014", "raw-message-storage-strategy", "SECRET_VALUE_014",
                "1", "RADIO", "{\"options\":[{\"value\":\"NONE\"}]}"), "配置014"));
        records.add(named(record("015", "raw-message-storage-strategy", "SECRET_VALUE_015",
                "1", "RADIO", "{\"options\":[{\"value\":\"NONE\",\"label\":12}]}"), "配置015"));
        records.add(named(record("016", "raw-message-storage-strategy", "SECRET_VALUE_016",
                "1", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"description\":1,\"tag\":false}]}"),
                "配置016"));
        records.add(named(record("017", "raw-message-storage-strategy", "SECRET_VALUE_017",
                "1", "RADIO", "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"tagType\":123}]}"),
                "配置017"));
        records.add(named(record("018", "raw-message-storage-strategy", "SECRET_VALUE_018",
                "1", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\",\"tagType\":\"SUCCESS\"}]}"),
                "配置018"));
        records.add(named(record("019", "raw-message-storage-strategy", "SECRET_VALUE_019",
                "1", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\"},{\"value\":\"NONE\",\"label\":\"NONE\"}]}"),
                "配置019"));
        records.add(named(record("020", "raw-message-storage-strategy", "SECRET_VALUE_020",
                "1", "RADIO", "{\"options\":[{\"value\":\"none\",\"label\":\"NONE\"}]}"), "配置020"));
        records.add(named(record("021", "tableRowDeleteStrategy", "SECRET_VALUE_021",
                "1", "RADIO", "{\"options\":[{\"value\":\"TRUNCATE\",\"label\":\"X\"}]}"), "配置021"));
        records.add(named(record("022", "realtime-batch-enabled-database-types", "SECRET_VALUE_022",
                "1", "CHECKBOX", "{\"options\":[{\"value\":\"postgres\",\"label\":\"X\"}]}"), "配置022"));
        records.add(named(record("023", "raw-message-storage-strategy", "SECRET_VALUE_023",
                "1", "RADIO",
                "{\"options\":[{\"value\":\"NONE\",\"label\":\"NONE\"},{\"value\":\"BOGUS\"},"
                        + "{\"value\":\"NONE\",\"label\":\"NONE\",\"description\":1}]}"), "配置023"));
        records.add(named(record("024", "raw-message-storage-strategy", "SECRET_VALUE_024",
                "1", "RADIO", "{\"options\":[{\"value\":123,\"label\":\"NONE\"}]}"), "配置024"));
        when(configMapper.selectList(any())).thenReturn(records);

        Map<String, String> expectedNames = new LinkedHashMap<>();
        expectedNames.put("001", "只读坏定义");
        expectedNames.put("002", "说明回退");
        expectedNames.put("003", "custom-key");
        expectedNames.put("004", "未定义配置项");
        for (int i = 5; i <= 24; i++) {
            expectedNames.put(String.format("%03d", i), "配置" + String.format("%03d", i));
        }
        Map<String, List<String>> expectedReasons = new LinkedHashMap<>();
        expectedReasons.put("001", Collections.singletonList("JSON 格式错误"));
        expectedReasons.put("002", Collections.singletonList("控件配置根节点必须为对象"));
        expectedReasons.put("003", Collections.singletonList("JSON 格式错误"));
        expectedReasons.put("004", Collections.singletonList("控件配置根节点必须为对象"));
        expectedReasons.put("005", Collections.singletonList("缺少控件定义"));
        expectedReasons.put("006", Collections.singletonList("缺少控件定义"));
        expectedReasons.put("007", Collections.singletonList("JSON 格式错误"));
        expectedReasons.put("008", Collections.singletonList("缺少 options 数组"));
        expectedReasons.put("009", Collections.singletonList("options 必须为数组"));
        expectedReasons.put("010", Collections.singletonList("options 不能为空数组"));
        expectedReasons.put("011", Collections.singletonList("第 1 个选项必须为对象"));
        expectedReasons.put("012", Collections.singletonList("第 1 个选项缺少 value"));
        expectedReasons.put("013", Collections.singletonList("第 1 个选项的 value 必须为非空白字符串"));
        expectedReasons.put("014", Collections.singletonList("第 1 个选项缺少 label"));
        expectedReasons.put("015", Collections.singletonList("第 1 个选项的 label 必须为非空白字符串"));
        expectedReasons.put("016", Arrays.asList(
                "第 1 个选项的 description 必须为字符串",
                "第 1 个选项的 tag 必须为字符串"));
        expectedReasons.put("017", Collections.singletonList("第 1 个选项的 tagType 必须为字符串"));
        expectedReasons.put("018", Collections.singletonList("第 1 个选项的 tagType 不在允许范围内"));
        expectedReasons.put("019", Collections.singletonList("第 2 个选项的 value 重复"));
        expectedReasons.put("020", Collections.singletonList("第 1 个选项的 value 超出允许值域"));
        expectedReasons.put("021", Collections.singletonList("第 1 个选项的 value 超出允许值域"));
        expectedReasons.put("022", Collections.singletonList("第 1 个选项的 value 超出允许值域"));
        expectedReasons.put("023", Arrays.asList(
                "第 2 个选项缺少 label",
                "第 2 个选项的 value 超出允许值域",
                "第 3 个选项的 description 必须为字符串",
                "第 3 个选项的 value 重复"));
        expectedReasons.put("024", Collections.singletonList("第 1 个选项的 value 必须为非空白字符串"));

        MvcResult result = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andReturn();
        String body = body(result);
        JsonNode root = objectMapper.readTree(body);

        assertEquals(200, result.getResponse().getStatus());
        assertEquals(40212, root.get("code").asInt());
        assertEquals("中心端配置加载失败", root.get("message").asText());
        assertNotNull(root.get("timestamp"));
        assertFalse(root.get("timestamp").asText().isEmpty());
        assertEquals(Arrays.asList("code", "message", "data", "timestamp"), fieldNames(root));

        JsonNode data = root.get("data");
        // data 仅含 errors，不含任何成功字段或部分成功数据
        assertEquals(Collections.singletonList("errors"), fieldNames(data));
        assertFalse(data.has("serverId"));
        assertFalse(data.has("configCount"));
        assertFalse(data.has("items"));
        assertFalse(data.has("categories"));

        JsonNode errors = data.get("errors");
        assertEquals(24, errors.size());
        for (int i = 0; i < 24; i++) {
            String id = String.format("%03d", i + 1);
            JsonNode error = errors.get(i);
            assertEquals(id, error.get("idServerConfig").asText());
            assertEquals(expectedNames.get(id), error.get("displayName").asText());
            List<String> reasons = new ArrayList<>();
            for (JsonNode reason : error.get("reasons")) {
                reasons.add(reason.asText());
                assertFalse(reason.asText().trim().isEmpty());
            }
            assertEquals(expectedReasons.get(id), reasons, "id=" + id);
            assertEquals(Arrays.asList("idServerConfig", "displayName", "reasons"), fieldNames(error));
        }

        // 脱敏检查：不回显配置值、原始 JSON、解析异常、SQL 或堆栈
        assertFalse(body.contains("SECRET_VALUE"));
        assertFalse(body.contains("BOGUS"));
        assertFalse(body.contains("TRUNCATE"));
        assertFalse(body.contains("postgres"));
        assertFalse(body.contains("\"options\""));
        assertFalse(body.contains("\"controlConfig\""));
        assertFalse(body.contains("\"configValue\""));
        assertFalse(body.contains("\"configKey\""));
        assertFalse(body.contains("\"isEditable\""));
        assertFalse(body.contains("\"items\""));
        assertFalse(body.contains("\"serverId\""));
        assertFalse(body.contains("\"configCount\""));
        assertFalse(body.contains("\"categories\""));
        assertFalse(body.contains("JsonParseException"));
        assertFalse(body.contains("JsonProcessingException"));
        assertFalse(body.contains("ORA-"));
        assertFalse(body.contains("at com.bsoft"));
        assertFalse(body.contains("SELECT "));
        assertFalse(body.contains("CDC_SERVER_CONFIG"));
    }

    @Test
    void get_unicodeWhitespaceBlankLabelAndValue_realSerialized40212WithFallbackAndNoLeak() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(categoryMapper.selectList(any())).thenReturn(Collections.emptyList());

        CdcServerConfig labelBlank = record("004", "raw-message-storage-strategy", "SECRET_RAW_004", "1", "RADIO",
                optionsJson("{\"value\":\"NONE\",\"label\":\"　　\"}"));
        labelBlank.setConfigName("　 ");
        labelBlank.setConfigDesc(" 策略回退说明 ");

        CdcServerConfig valueBlank = record("005", "raw-message-storage-strategy", "SECRET_RAW_005", "1", "RADIO",
                optionsJson("{\"value\":\"　 \",\"label\":\"NONE\"}"));
        valueBlank.setConfigName("配置005");

        when(configMapper.selectList(any())).thenReturn(Arrays.asList(labelBlank, valueBlank));

        MvcResult result = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40212))
                .andExpect(jsonPath("$.message").value("中心端配置加载失败"))
                .andExpect(jsonPath("$.data.errors[0].idServerConfig").value("004"))
                .andExpect(jsonPath("$.data.errors[0].displayName").value(" 策略回退说明 "))
                .andExpect(jsonPath("$.data.errors[0].reasons[0]")
                        .value("第 1 个选项的 label 必须为非空白字符串"))
                .andExpect(jsonPath("$.data.errors[1].idServerConfig").value("005"))
                .andExpect(jsonPath("$.data.errors[1].displayName").value("配置005"))
                .andExpect(jsonPath("$.data.errors[1].reasons[0]")
                        .value("第 1 个选项的 value 必须为非空白字符串"))
                .andReturn();

        String body = body(result);
        JsonNode root = objectMapper.readTree(body);
        assertEquals(Collections.singletonList("errors"), fieldNames(root.get("data")));
        assertEquals(2, root.get("data").get("errors").size());
        assertEquals(1, root.get("data").get("errors").get(0).get("reasons").size());
        assertEquals(1, root.get("data").get("errors").get(1).get("reasons").size());
        assertFalse(body.contains("超出允许值域"));
        assertFalse(body.contains("SECRET_RAW"));
        assertFalse(body.contains("controlConfig"));
        assertFalse(body.contains("configValue"));
        assertFalse(body.contains("items"));
        assertFalse(body.contains("serverId"));
        assertFalse(body.contains("configCount"));
        assertFalse(body.contains("categories"));
        assertFalse(body.contains("　"));
        assertFalse(body.contains(" "));
        verify(serverMapper, times(1)).selectList(any());
        verify(configMapper, times(1)).selectList(any());
    }

    @Test
    void get_retryAfterFix_returns200OnSecondCallAndReadsOncePerGet() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(categoryMapper.selectList(any())).thenReturn(Collections.emptyList());
        CdcServerConfig bad = record("004", "raw-message-storage-strategy", "NONE", "1", "RADIO", "{");
        bad.setConfigDesc("策略");
        CdcServerConfig fixed = record("004", "raw-message-storage-strategy", "NONE", "1", "RADIO",
                optionsJson("{\"value\":\"NONE\",\"label\":\"NONE\"}",
                        "{\"value\":\"COMPRESS\",\"label\":\"COMPRESS\"}"));
        fixed.setConfigDesc("策略");
        when(configMapper.selectList(any()))
                .thenReturn(Collections.singletonList(bad), Collections.singletonList(fixed));

        MvcResult first = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstRoot = objectMapper.readTree(body(first));
        assertEquals(40212, firstRoot.get("code").asInt());
        assertEquals(Collections.singletonList("errors"), fieldNames(firstRoot.get("data")));
        assertEquals("004", firstRoot.get("data").get("errors").get(0).get("idServerConfig").asText());
        assertFalse(firstRoot.get("data").has("items"));

        MvcResult second = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.serverId").value("S1"))
                .andExpect(jsonPath("$.data.configCount").value(1))
                .andExpect(jsonPath("$.data.categories").isArray())
                .andExpect(jsonPath("$.data.items[0].idServerConfig").value("004"))
                .andExpect(jsonPath("$.data.items[0].controlConfig.options[0].value").value("NONE"))
                .andExpect(jsonPath("$.data.items[0].controlConfig.options[1].value").value("COMPRESS"))
                .andReturn();
        assertFalse(objectMapper.readTree(body(second)).get("data").has("errors"));

        verify(serverMapper, times(2)).selectList(any());
        verify(configMapper, times(2)).selectList(any());
        verify(categoryMapper, times(2)).selectList(any());
    }

    @Test
    void postSaveSucceedsThenGet40212_doesNotChangeSaveConclusion() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        CdcServerConfig editable = record("C1", "auto-create-table", "true", "1", "SWITCH", null);
        when(configMapper.selectById("C1")).thenReturn(editable);
        when(configMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        mockMvc.perform(post("/api/server-config/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"idServerConfig\":\"C1\",\"configValue\":\" false \"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        ArgumentCaptor<LambdaUpdateWrapper<CdcServerConfig>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(configMapper, times(1)).update(any(), captor.capture());
        LambdaUpdateWrapper<CdcServerConfig> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSet().contains("CONFIG_VALUE"));
        assertFalse(wrapper.getSqlSet().contains("CONTROL_CONFIG"));
        assertFalse(wrapper.getSqlSet().contains("IS_EDITABLE"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue("false"));
        assertFalse(wrapper.getParamNameValuePairs().containsValue(" false "));

        CdcServerConfig badDefinition = record("004", "raw-message-storage-strategy", "NONE", "1", "RADIO", "{");
        badDefinition.setConfigDesc("策略");
        when(configMapper.selectList(any())).thenReturn(Collections.singletonList(badDefinition));
        when(categoryMapper.selectList(any())).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40212))
                .andExpect(jsonPath("$.message").value("中心端配置加载失败"))
                .andExpect(jsonPath("$.data.errors[0].idServerConfig").value("004"))
                .andExpect(jsonPath("$.data.errors[0].displayName").value("策略"))
                .andExpect(jsonPath("$.data.errors[0].reasons[0]").value("JSON 格式错误"));
        verify(configMapper, times(1)).update(any(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void get_emptyConfigAndCategories_returnsEmptyArrays() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(configMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(categoryMapper.selectList(any())).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.serverId").value("S1"))
                .andExpect(jsonPath("$.data.configCount").value(0))
                .andExpect(jsonPath("$.data.categories").isArray())
                .andExpect(jsonPath("$.data.categories").isEmpty())
                .andExpect(jsonPath("$.data.items").isArray())
                .andExpect(jsonPath("$.data.items").isEmpty());

        verify(configMapper, times(1)).selectList(any());
        verify(categoryMapper, times(1)).selectList(any());
    }

    @Test
    void get_configQueryFailure_usesOriginalErrorPathNot40212() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(configMapper.selectList(any()))
                .thenThrow(new RuntimeException("SELECT * FROM CDC_SERVER_CONFIG"));

        MvcResult result = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isInternalServerError())
                .andReturn();
        JsonNode root = objectMapper.readTree(body(result));
        assertEquals(500, root.get("code").asInt());
        assertEquals("服务器内部错误", root.get("message").asText());
        assertFalse(body(result).contains("SELECT"));
        assertFalse(body(result).contains("CDC_SERVER_CONFIG"));
        verify(categoryMapper, never()).selectList(any());
    }

    @Test
    void get_categoryQueryFailure_usesOriginalErrorPathNotEmpty() throws Exception {
        when(serverMapper.selectList(any())).thenReturn(Collections.singletonList(server("S1")));
        when(configMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(categoryMapper.selectList(any())).thenThrow(new RuntimeException("dict query failed"));

        MvcResult result = mockMvc.perform(get("/api/server-config"))
                .andExpect(status().isInternalServerError())
                .andReturn();
        JsonNode root = objectMapper.readTree(body(result));
        assertEquals(500, root.get("code").asInt());
        assertEquals("服务器内部错误", root.get("message").asText());
        assertFalse(body(result).contains("dict query failed"));
    }
}
