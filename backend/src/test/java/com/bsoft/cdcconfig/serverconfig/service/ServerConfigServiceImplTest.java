package com.bsoft.cdcconfig.serverconfig.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.SharedString;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.bsoft.cdcconfig.common.exception.BusinessException;
import com.bsoft.cdcconfig.serverconfig.dto.ServerConfigSaveItem;
import com.bsoft.cdcconfig.serverconfig.dto.ServerConfigSaveRequest;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServer;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfigCategory;
import com.bsoft.cdcconfig.serverconfig.exception.ServerConfigControlConfigInvalidException;
import com.bsoft.cdcconfig.serverconfig.exception.ServerConfigErrorCode;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigCategoryMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerMapper;
import com.bsoft.cdcconfig.serverconfig.service.impl.ServerConfigServiceImpl;
import com.bsoft.cdcconfig.serverconfig.vo.ServerConfigItemVO;
import com.bsoft.cdcconfig.serverconfig.vo.ServerConfigLoadErrorVO;
import com.bsoft.cdcconfig.serverconfig.vo.ServerConfigPageVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 中心端配置服务实现测试（SC-DESIGN-022、设计 §20）。
 * 覆盖唯一中心端识别、分类字典、全量定义校验与错误聚合、三重编辑判定、保存重查校验与事务注解。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ServerConfigServiceImplTest {

    @Mock
    private CdcServerMapper cdcServerMapper;

    @Mock
    private CdcServerConfigMapper cdcServerConfigMapper;

    @Mock
    private CdcServerConfigCategoryMapper cdcServerConfigCategoryMapper;

    @InjectMocks
    private ServerConfigServiceImpl service;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        GlobalConfigUtils.setGlobalConfig(configuration, GlobalConfigUtils.defaults());
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServer.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServerConfig.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServerConfigCategory.class);
    }

    private CdcServer server(String id) {
        CdcServer s = new CdcServer();
        s.setServerId(id);
        return s;
    }

    private CdcServerConfig configOnServer(String id, String serverId, String key, String value, String editable) {
        CdcServerConfig c = new CdcServerConfig();
        c.setIdServerConfig(id);
        c.setServerId(serverId);
        c.setConfigKey(key);
        c.setConfigValue(value);
        c.setIsEditable(editable);
        return c;
    }

    private CdcServerConfig config(String id, String key, String value, String editable, String controlType) {
        CdcServerConfig c = configOnServer(id, "S1", key, value, editable);
        c.setControlType(controlType);
        return c;
    }

    private CdcServerConfigCategory category(String id, String name, Integer sortNo) {
        CdcServerConfigCategory c = new CdcServerConfigCategory();
        c.setCategoryId(id);
        c.setCategoryName(name);
        c.setSortNo(sortNo);
        return c;
    }

    private ServerConfigSaveItem item(String id, String value) {
        return new ServerConfigSaveItem(id, value);
    }

    private ServerConfigSaveRequest request(ServerConfigSaveItem... items) {
        return new ServerConfigSaveRequest(Arrays.asList(items));
    }

    private static String optionsJson(String... values) {
        StringBuilder sb = new StringBuilder("{\"options\":[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"value\":\"").append(values[i]).append("\",\"label\":\"").append(values[i]).append("\"}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private void stubServer(String serverId) {
        when(cdcServerMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.singletonList(server(serverId)));
    }

    // ---- getPage：唯一中心端识别（SC-DB-030） ----

    @Test
    void getPage_noServer_shouldThrowServerNotRegistered() {
        when(cdcServerMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        BusinessException ex = assertThrows(BusinessException.class, service::getPage);

        assertEquals(ServerConfigErrorCode.SERVER_NOT_REGISTERED, ex.getCode());
    }

    @Test
    void getPage_multipleServers_shouldThrowServerMultipleFound() {
        when(cdcServerMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(server("S1"), server("S2")));

        BusinessException ex = assertThrows(BusinessException.class, service::getPage);

        assertEquals(ServerConfigErrorCode.SERVER_MULTIPLE_FOUND, ex.getCode());
    }

    @Test
    void getPage_emptyConfigsAndEmptyCategories_shouldReturnEmptyArrays() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList());

        ServerConfigPageVO vo = service.getPage();

        assertEquals("S1", vo.getServerId());
        assertEquals(0, vo.getConfigCount());
        assertTrue(vo.getItems().isEmpty());
        assertTrue(vo.getCategories().isEmpty());
    }

    @Test
    void getPage_withConfigs_shouldReturnItemsCategoriesAndOrderQuery() {
        stubServer("S1");
        CdcServerConfig c1 = config("C1", "snapshotBatchSize", "150", "1", "INTEGER");
        CdcServerConfig c2 = config("C2", "auto-create-table", "true", "1", "SWITCH");
        c1.setCategoryId("PERFORMANCE");
        c1.setConfigName("全量快照每批次处理的记录数");
        c1.setSortNo(10);
        c2.setCategoryId("DDL");
        c2.setConfigName("自动创建目标表");
        c2.setSortNo(10);
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Arrays.asList(c1, c2));
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(
                        category("DDL", "表结构自动化", 40),
                        category("PERFORMANCE", "快照与写入性能", 20)));

        ServerConfigPageVO vo = service.getPage();

        assertEquals("S1", vo.getServerId());
        assertEquals(2, vo.getConfigCount());
        assertEquals(2, vo.getCategories().size());
        // 服务层按 Mapper 返回顺序传输，不二次排序/过滤分类
        assertEquals("DDL", vo.getCategories().get(0).getCategoryId());
        assertEquals("表结构自动化", vo.getCategories().get(0).getCategoryName());
        assertEquals(Integer.valueOf(40), vo.getCategories().get(0).getSortNo());
        assertEquals("PERFORMANCE", vo.getCategories().get(1).getCategoryId());
        assertEquals(2, vo.getItems().size());
        assertEquals("C1", vo.getItems().get(0).getIdServerConfig());
        assertEquals("PERFORMANCE", vo.getItems().get(0).getCategoryId());
        assertEquals("全量快照每批次处理的记录数", vo.getItems().get(0).getConfigName());
        assertEquals(Integer.valueOf(10), vo.getItems().get(0).getSortNo());
        assertEquals("INTEGER", vo.getItems().get(0).getControlType());
        assertNull(vo.getItems().get(0).getControlConfig());
        assertTrue(vo.getItems().get(0).isEditable());
        assertEquals("C2", vo.getItems().get(1).getIdServerConfig());

        ArgumentCaptor<LambdaQueryWrapper<CdcServerConfig>> wrapperCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(cdcServerConfigMapper).selectList(wrapperCaptor.capture());
        LambdaQueryWrapper<CdcServerConfig> queryWrapper = wrapperCaptor.getValue();
        String lastSql = readLastSql(queryWrapper);
        assertTrue(lastSql.contains("ORDER BY ID_SERVER_CONFIG ASC"));
        assertFalse(lastSql.contains("CONFIG_KEY ASC NULLS LAST"));
        assertTrue(queryWrapper.getSqlSegment().contains("SERVER_ID"));
        assertTrue(queryWrapper.getParamNameValuePairs().containsValue("S1"));

        ArgumentCaptor<LambdaQueryWrapper<CdcServerConfigCategory>> categoryCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(cdcServerConfigCategoryMapper).selectList(categoryCaptor.capture());
        assertTrue(categoryCaptor.getValue().getParamNameValuePairs().isEmpty());
        verify(cdcServerConfigMapper, never()).selectById(any());
    }

    @Test
    void getPage_configQueryFailure_shouldPropagate() {
        stubServer("S1");
        IllegalArgumentException failure = new IllegalArgumentException("query failed");
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class))).thenThrow(failure);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, service::getPage);
        assertEquals(failure, ex);
        verify(cdcServerConfigCategoryMapper, never()).selectList(any());
    }

    @Test
    void getPage_categoryQueryFailure_shouldPropagateNotBecomeEmpty() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
        IllegalStateException failure = new IllegalStateException("dict failed");
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class))).thenThrow(failure);

        IllegalStateException ex = assertThrows(IllegalStateException.class, service::getPage);
        assertEquals(failure, ex);
    }

    @Test
    void getPage_duplicateAndBlankKeysAndMissingCategories_preserved() {
        stubServer("S1");
        CdcServerConfig dup1 = config("001", "auto-create-table", "true", "1", "SWITCH");
        CdcServerConfig dup2 = config("002", "auto-create-table", "false", "1", "SWITCH");
        CdcServerConfig nullKey = config("003", null, "x", "1", "TEXT");
        CdcServerConfig blankKey = config("004", "   ", "y", "1", "TEXT");
        nullKey.setCategoryId(null);
        blankKey.setCategoryId("   ");
        dup1.setCategoryId("NO_SUCH_CATEGORY");
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(dup1, dup2, nullKey, blankKey));
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.singletonList(category("DDL", "表结构自动化", 40)));

        ServerConfigPageVO vo = service.getPage();

        assertEquals(4, vo.getItems().size());
        assertEquals(4, vo.getConfigCount());
        assertEquals("001", vo.getItems().get(0).getIdServerConfig());
        assertEquals("002", vo.getItems().get(1).getIdServerConfig());
        assertEquals("auto-create-table", vo.getItems().get(0).getConfigKey());
        assertEquals("auto-create-table", vo.getItems().get(1).getConfigKey());
        assertNull(vo.getItems().get(2).getConfigKey());
        assertEquals("   ", vo.getItems().get(3).getConfigKey());
        assertNull(vo.getItems().get(2).getCategoryId());
        assertEquals("   ", vo.getItems().get(3).getCategoryId());
        // 失效分类原样返回，由前端回退，不丢行
        assertEquals("NO_SUCH_CATEGORY", vo.getItems().get(0).getCategoryId());
        assertTrue(vo.getItems().get(0).isEditable());
        assertTrue(vo.getItems().get(1).isEditable());
        assertFalse(vo.getItems().get(2).isEditable());
        verify(cdcServerConfigMapper, times(1)).selectList(any(LambdaQueryWrapper.class));
    }

    @Test
    void getPage_editableRequiresFlagKeyAndCompatibleControl() {
        stubServer("S1");
        List<CdcServerConfig> records = new ArrayList<>();
        records.add(config("01", "auto-create-table", "true", "1", "SWITCH"));          // true
        records.add(config("02", "auto-create-table", "true", "0", "SWITCH"));          // flag 0
        records.add(config("03", "monitor-metric-topic-name", "x", "1", "TEXT"));       // topic key
        records.add(config("04", "auto-create-table", "true", null, "SWITCH"));         // flag null
        records.add(config("05", "auto-create-table", "true", "1", null));              // missing control
        records.add(config("06", "auto-create-table", "true", "1", "TEXT"));            // mismatch
        records.add(config("07", "auto-create-table", "true", "1", "switch"));          // unknown/lowercase
        records.add(config("08", "snapshotBatchSize", "150", "1", "INTEGER"));          // true
        records.add(config("09", "unknown-key", "x", "1", "TEXT"));                     // unknown key
        CdcServerConfig deleteStrategy = config("10", "tableRowDeleteStrategy", "DELETE", "1", "RADIO");
        deleteStrategy.setControlConfig(optionsJson("DELETE", "DELETE_FLAG"));
        records.add(deleteStrategy);                                                     // true
        records.add(config("11", "realtime-batch-enabled-database-types", "doris", "1", "TEXT")); // mismatch
        CdcServerConfig withValidDefinition = config("12", "raw-message-storage-strategy", "NONE", "1", "RADIO");
        withValidDefinition.setControlConfig(optionsJson("NONE", "PLAIN", "COMPRESS"));
        records.add(withValidDefinition);                                               // true

        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(records);
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList());

        ServerConfigPageVO vo = service.getPage();

        assertEquals(12, vo.getItems().size());
        assertTrue(vo.getItems().get(0).isEditable());
        assertFalse(vo.getItems().get(1).isEditable());
        assertFalse(vo.getItems().get(2).isEditable());
        assertFalse(vo.getItems().get(3).isEditable());
        assertFalse(vo.getItems().get(4).isEditable());
        assertFalse(vo.getItems().get(5).isEditable());
        assertFalse(vo.getItems().get(6).isEditable());
        assertTrue(vo.getItems().get(7).isEditable());
        assertFalse(vo.getItems().get(8).isEditable());
        assertTrue(vo.getItems().get(9).isEditable());
        assertFalse(vo.getItems().get(10).isEditable());
        assertTrue(vo.getItems().get(11).isEditable());
    }

    @Test
    void getPage_cardControlConfig_returnsValidatedObject_ordinaryNotOutput() {
        stubServer("S1");
        CdcServerConfig radio = config("004", "raw-message-storage-strategy", "NONE", "1", "RADIO");
        radio.setControlConfig("{\"options\":[{\"extra\":\"x\",\"description\":\"不存储原始消息。\","
                + "\"value\":\"NONE\",\"label\":\"NONE\"},{\"value\":\"PLAIN\",\"label\":\"PLAIN\"}]}");
        CdcServerConfig checkbox = config("008", "realtime-batch-enabled-database-types", "doris", "1", "CHECKBOX");
        checkbox.setControlConfig(optionsJson("doris", "oracle", "mysql"));
        CdcServerConfig text = config("001", "server-log-topic-name", "topic", "0", "TEXT");
        text.setControlConfig("{\"ignored\":true}");
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(radio, checkbox, text));
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList());

        ServerConfigPageVO vo = service.getPage();

        Map<String, Object> radioConfig = vo.getItems().get(0).getControlConfig();
        assertNotNull(radioConfig);
        List<?> radioOptions = (List<?>) radioConfig.get("options");
        assertEquals(2, radioOptions.size());
        Map<?, ?> first = (Map<?, ?>) radioOptions.get(0);
        assertEquals("NONE", first.get("value"));
        assertEquals("NONE", first.get("label"));
        assertEquals("不存储原始消息。", first.get("description"));
        assertFalse(first.containsKey("extra"));
        assertNotNull(vo.getItems().get(1).getControlConfig());
        assertEquals(3, ((List<?>) vo.getItems().get(1).getControlConfig().get("options")).size());
        // 普通控件即使库中有合法对象定义也不下发
        assertNull(vo.getItems().get(2).getControlConfig());
    }

    @Test
    void getPage_invalidCurrentValues_doNotTrigger40212AndStayRaw() {
        stubServer("S1");
        CdcServerConfig snapshot = config("003", "snapshotBatchSize", "600", "1", "INTEGER");
        CdcServerConfig flag = config("006", "auto-create-table", "TRUE", "1", "SWITCH");
        CdcServerConfig dbTypes = config("008", "realtime-batch-enabled-database-types", "", "1", "CHECKBOX");
        dbTypes.setControlConfig(optionsJson("doris", "oracle", "mysql"));
        CdcServerConfig radio = config("004", "raw-message-storage-strategy", "none", "1", "RADIO");
        radio.setControlConfig(optionsJson("NONE", "PLAIN", "COMPRESS"));
        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(snapshot, flag, dbTypes, radio));
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList());

        ServerConfigPageVO vo = service.getPage();

        assertEquals(4, vo.getItems().size());
        assertEquals("600", vo.getItems().get(0).getConfigValue());
        assertEquals("TRUE", vo.getItems().get(1).getConfigValue());
        assertEquals("", vo.getItems().get(2).getConfigValue());
        assertEquals("none", vo.getItems().get(3).getConfigValue());
        // 定义合法时当前值非法仍可编辑修正，不自动填默认值
        assertTrue(vo.getItems().get(0).isEditable());
        assertTrue(vo.getItems().get(1).isEditable());
        assertTrue(vo.getItems().get(2).isEditable());
        assertTrue(vo.getItems().get(3).isEditable());
    }

    @Test
    void getPage_invalidDefinitions_aggregateSortedErrorsAndDisplayNameFallback() {
        stubServer("S1");
        CdcServerConfig nameBlank = config("10", "server-log-topic-name", "v", "0", "TEXT");
        nameBlank.setConfigName("   ");
        nameBlank.setConfigDesc("说明文本");
        nameBlank.setConfigKey("server-log-topic-name");
        nameBlank.setControlConfig("{");

        CdcServerConfig withName = config("2", "server-log-topic-name", "v", "0", "TEXT");
        withName.setConfigName("名称文本");
        withName.setControlConfig("[]");

        CdcServerConfig withKey = config("003", "custom-key", "v", "0", "TEXT");
        withKey.setControlConfig("{\"a\":1} trailing");

        CdcServerConfig undefined = config("000", null, "v", "0", "TEXT");
        undefined.setConfigName(" ");
        undefined.setConfigDesc(null);
        undefined.setControlConfig("null");

        CdcServerConfig multiTemplate = config("005", "raw-message-storage-strategy", "NONE", "1", "RADIO");
        multiTemplate.setConfigName("策略");
        multiTemplate.setControlConfig("{\"options\":[{\"value\":\"BOGUS\"},{\"value\":\"NONE\",\"label\":\"NONE\"},"
                + "{\"value\":\"NONE\",\"label\":\"NONE\"}]}");

        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(nameBlank, withName, withKey, undefined, multiTemplate));
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList());

        ServerConfigControlConfigInvalidException ex = assertThrows(
                ServerConfigControlConfigInvalidException.class, service::getPage);

        assertEquals(ServerConfigErrorCode.CONTROL_CONFIG_INVALID, ex.getCode());
        assertEquals("中心端配置加载失败", ex.getMessage());
        List<ServerConfigLoadErrorVO> errors = ex.getErrors();
        assertEquals(5, errors.size());
        // 按 ID 字符串升序：000 < 003 < 005 < 10 < 2
        assertEquals("000", errors.get(0).getIdServerConfig());
        assertEquals("未定义配置项", errors.get(0).getDisplayName());
        assertEquals(Collections.singletonList("控件配置根节点必须为对象"), errors.get(0).getReasons());

        assertEquals("003", errors.get(1).getIdServerConfig());
        assertEquals("custom-key", errors.get(1).getDisplayName());
        assertEquals("JSON 格式错误", errors.get(1).getReasons().get(0));

        assertEquals("005", errors.get(2).getIdServerConfig());
        assertEquals("策略", errors.get(2).getDisplayName());
        assertEquals(3, errors.get(2).getReasons().size());
        assertTrue(errors.get(2).getReasons().contains("第 1 个选项缺少 label"));
        assertTrue(errors.get(2).getReasons().contains("第 1 个选项的 value 超出允许值域"));
        assertTrue(errors.get(2).getReasons().contains("第 3 个选项的 value 重复"));

        assertEquals("10", errors.get(3).getIdServerConfig());
        assertEquals("说明文本", errors.get(3).getDisplayName());
        assertEquals("JSON 格式错误", errors.get(3).getReasons().get(0));

        assertEquals("2", errors.get(4).getIdServerConfig());
        assertEquals("名称文本", errors.get(4).getDisplayName());
        assertEquals("控件配置根节点必须为对象", errors.get(4).getReasons().get(0));

        for (ServerConfigLoadErrorVO error : errors) {
            assertFalse(error.getReasons().isEmpty());
            for (String reason : error.getReasons()) {
                assertFalse(reason.contains("{"));
                assertFalse(reason.contains("NONE"));
                assertFalse(reason.contains("BOGUS"));
            }
        }
    }

    @Test
    void getPage_displayNameFallback_unicodeBlankAwareAndKeepsOriginalText() {
        stubServer("S1");
        CdcServerConfig nameUnicodeBlank = config("01", "key-a", "v", "0", "TEXT");
        nameUnicodeBlank.setConfigName("　 ");
        nameUnicodeBlank.setConfigDesc("　");
        nameUnicodeBlank.setControlConfig("{");

        CdcServerConfig descWithSpaces = config("02", "key-b", "v", "0", "TEXT");
        descWithSpaces.setConfigName(" \t　  ");
        descWithSpaces.setConfigDesc(" 保留说明　 ");
        descWithSpaces.setControlConfig("[]");

        CdcServerConfig nameWithSpaces = config("03", "key-c", "v", "0", "TEXT");
        nameWithSpaces.setConfigName("  名称  ");
        nameWithSpaces.setConfigDesc("不应选中");
        nameWithSpaces.setControlConfig("{\"a\":1} trailing");

        CdcServerConfig allBlank = config("04", " 　 ", "v", "0", "TEXT");
        allBlank.setConfigName("　");
        allBlank.setConfigDesc(" \t ");
        allBlank.setControlConfig("null");

        when(cdcServerConfigMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Arrays.asList(nameUnicodeBlank, descWithSpaces, nameWithSpaces, allBlank));
        when(cdcServerConfigCategoryMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList());

        ServerConfigControlConfigInvalidException ex = assertThrows(
                ServerConfigControlConfigInvalidException.class, service::getPage);

        List<ServerConfigLoadErrorVO> errors = ex.getErrors();
        assertEquals(4, errors.size());
        assertEquals("key-a", errors.get(0).getDisplayName());
        assertEquals(" 保留说明　 ", errors.get(1).getDisplayName());
        assertEquals("  名称  ", errors.get(2).getDisplayName());
        assertEquals("未定义配置项", errors.get(3).getDisplayName());
        assertEquals(Collections.singletonList("JSON 格式错误"), errors.get(0).getReasons());
        assertEquals(Collections.singletonList("控件配置根节点必须为对象"), errors.get(1).getReasons());
        assertEquals(Collections.singletonList("JSON 格式错误"), errors.get(2).getReasons());
        assertEquals(Collections.singletonList("控件配置根节点必须为对象"), errors.get(3).getReasons());
    }

    // ---- save：逐条重查、校验、规范化更新（设计 §20.3） ----

    @Test
    void save_success_normalizesValueAndUpdatesOnlyConfigValue() {
        stubServer("S1");
        CdcServerConfig record = config("C1", "realtime-batch-enabled-database-types", "doris", "1", "CHECKBOX");
        record.setControlConfig(optionsJson("doris", "oracle", "mysql"));
        when(cdcServerConfigMapper.selectById("C1")).thenReturn(record);
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service.save(request(item("C1", "MYSQL ,doris")));

        ArgumentCaptor<LambdaUpdateWrapper<CdcServerConfig>> updateCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(cdcServerConfigMapper).update(eq(null), updateCaptor.capture());
        LambdaUpdateWrapper<CdcServerConfig> updateWrapper = updateCaptor.getValue();
        assertTrue(updateWrapper.getParamNameValuePairs().containsValue("doris,mysql"));
        assertFalse(updateWrapper.getParamNameValuePairs().containsValue("MYSQL ,doris"));
        String sqlSet = updateWrapper.getSqlSet();
        assertNotNull(sqlSet);
        assertTrue(sqlSet.contains("CONFIG_VALUE"));
        assertFalse(sqlSet.contains("CATEGORY_ID"));
        assertFalse(sqlSet.contains("CONFIG_NAME"));
        assertFalse(sqlSet.contains("SORT_NO"));
        assertFalse(sqlSet.contains("CONTROL_TYPE"));
        assertFalse(sqlSet.contains("CONTROL_CONFIG"));
        assertFalse(sqlSet.contains("SERVER_ID"));
        assertFalse(sqlSet.contains("IS_EDITABLE"));
        assertTrue(updateWrapper.getSqlSegment().contains("ID_SERVER_CONFIG"));
        assertTrue(updateWrapper.getParamNameValuePairs().containsValue("C1"));
    }

    @Test
    void save_snapshotBatchSize_acceptsNewRangeAndRejectsOldBoundaries() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "snapshotBatchSize", "150", "1", "INTEGER"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        for (String value : new String[]{"100", "150", "399", "500"}) {
            service.save(request(item("C1", value)));
        }
        ArgumentCaptor<LambdaUpdateWrapper<CdcServerConfig>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(cdcServerConfigMapper, times(4)).update(eq(null), captor.capture());
        List<LambdaUpdateWrapper<CdcServerConfig>> wrappers = captor.getAllValues();
        assertEquals("100", findParamValue(wrappers.get(0)));
        assertEquals("150", findParamValue(wrappers.get(1)));
        assertEquals("399", findParamValue(wrappers.get(2)));
        assertEquals("500", findParamValue(wrappers.get(3)));

        for (String value : new String[]{"99", "501", "10000", "100.5", "1e2", "+100", "-5",
                "2147483648", "9999999999999999999999999999999999999999"}) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> service.save(request(item("C1", value))));
            assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, ex.getCode(), "value=" + value);
        }
        BusinessException empty = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "   "))));
        assertEquals(ServerConfigErrorCode.VALUE_EMPTY, empty.getCode());
    }

    @Test
    void save_booleanAndRadioDomains_normalizedAndValidated() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("B1"))
                .thenReturn(config("B1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("B2"))
                .thenReturn(config("B2", "auto-expand-column-length", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("R1"))
                .thenReturn(config("R1", "raw-message-storage-strategy", "NONE", "1", "RADIO"));
        when(cdcServerConfigMapper.selectById("R2"))
                .thenReturn(config("R2", "tableRowDeleteStrategy", "DELETE", "1", "RADIO"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service.save(request(item("B1", " false "), item("B2", "true"),
                item("R1", " COMPRESS "), item("R2", "DELETE_FLAG")));

        ArgumentCaptor<LambdaUpdateWrapper<CdcServerConfig>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(cdcServerConfigMapper, times(4)).update(eq(null), captor.capture());
        assertEquals("false", findParamValue(captor.getAllValues().get(0)));
        assertEquals("true", findParamValue(captor.getAllValues().get(1)));
        assertEquals("COMPRESS", findParamValue(captor.getAllValues().get(2)));
        assertEquals("DELETE_FLAG", findParamValue(captor.getAllValues().get(3)));

        BusinessException boolEx = assertThrows(BusinessException.class,
                () -> service.save(request(item("B1", "TRUE"))));
        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, boolEx.getCode());
        BusinessException radioEx = assertThrows(BusinessException.class,
                () -> service.save(request(item("R1", "none"))));
        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, radioEx.getCode());
    }

    @Test
    void save_oldDbTypesKey_shouldThrowConfigKeyNotSupported() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "realtime-insert-batch-enabled-database-types", "doris", "1", "CHECKBOX"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "doris,mysql"))));

        assertEquals(ServerConfigErrorCode.CONFIG_KEY_NOT_SUPPORTED, ex.getCode());
        verify(cdcServerConfigMapper, never()).update(any(), any());
    }

    @Test
    void save_topicOrUnknownKey_shouldThrowConfigKeyNotSupported() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "server-log-topic-name", "topic", "1", "TEXT"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(config("C2", "custom-key", "x", "1", "TEXT"));

        assertEquals(ServerConfigErrorCode.CONFIG_KEY_NOT_SUPPORTED,
                assertThrows(BusinessException.class, () -> service.save(request(item("C1", "new-topic")))).getCode());
        assertEquals(ServerConfigErrorCode.CONFIG_KEY_NOT_SUPPORTED,
                assertThrows(BusinessException.class, () -> service.save(request(item("C2", "y")))).getCode());
    }

    @Test
    void save_recordNotFound_shouldThrowConfigRecordNotFound() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1")).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "true"))));

        assertEquals(ServerConfigErrorCode.CONFIG_RECORD_NOT_FOUND, ex.getCode());
    }

    @Test
    void save_wrongServerOwner_shouldThrowServerBelongingMismatch() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(configOnServer("C1", "S2", "auto-create-table", "true", "1"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "true"))));

        assertEquals(ServerConfigErrorCode.SERVER_BELONGING_MISMATCH, ex.getCode());
    }

    @Test
    void save_notEditableFlag_shouldThrowConfigNotEditable() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "auto-create-table", "true", "0", "SWITCH"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(config("C2", "auto-create-table", "true", null, "SWITCH"));

        assertEquals(ServerConfigErrorCode.CONFIG_NOT_EDITABLE,
                assertThrows(BusinessException.class, () -> service.save(request(item("C1", "false")))).getCode());
        assertEquals(ServerConfigErrorCode.CONFIG_NOT_EDITABLE,
                assertThrows(BusinessException.class, () -> service.save(request(item("C2", "false")))).getCode());
    }

    @Test
    void save_controlTypeIncompatibleOrMissing_shouldThrowConfigNotEditable() {
        stubServer("S1");
        CdcServerConfig missing = config("C1", "auto-create-table", "true", "1", null);
        CdcServerConfig mismatch = config("C2", "auto-create-table", "true", "1", "TEXT");
        CdcServerConfig lower = config("C3", "auto-create-table", "true", "1", "switch");
        CdcServerConfig padded = config("C4", "auto-create-table", "true", "1", " SWITCH ");
        CdcServerConfig checkboxOnRadioKey = config("C5", "raw-message-storage-strategy", "NONE", "1", "CHECKBOX");
        when(cdcServerConfigMapper.selectById("C1")).thenReturn(missing);
        when(cdcServerConfigMapper.selectById("C2")).thenReturn(mismatch);
        when(cdcServerConfigMapper.selectById("C3")).thenReturn(lower);
        when(cdcServerConfigMapper.selectById("C4")).thenReturn(padded);
        when(cdcServerConfigMapper.selectById("C5")).thenReturn(checkboxOnRadioKey);

        for (String id : new String[]{"C1", "C2", "C3", "C4", "C5"}) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> service.save(request(item(id, "false"))));
            assertEquals(ServerConfigErrorCode.CONFIG_NOT_EDITABLE, ex.getCode(), "id=" + id);
        }
        verify(cdcServerConfigMapper, never()).update(any(), any());
    }

    @Test
    void save_doesNotRelyOnControlConfigOptionsOrJson() {
        stubServer("S1");
        // 控件 JSON 损坏不影响保存，且 options 缺项不限制合法值域
        CdcServerConfig radio = config("R1", "raw-message-storage-strategy", "NONE", "1", "RADIO");
        radio.setControlConfig("{broken");
        CdcServerConfig checkbox = config("C1", "realtime-batch-enabled-database-types", "doris", "1", "CHECKBOX");
        checkbox.setControlConfig("{\"options\":[{\"value\":\"mysql\",\"label\":\"mysql\"}]}");
        when(cdcServerConfigMapper.selectById("R1")).thenReturn(radio);
        when(cdcServerConfigMapper.selectById("C1")).thenReturn(checkbox);
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service.save(request(item("R1", "PLAIN"), item("C1", "oracle,doris")));

        verify(cdcServerConfigMapper, times(2)).update(eq(null), any(LambdaUpdateWrapper.class));

        // options 中出现非法值也不会被授权保存
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("R1", "BOGUS"))));
        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, ex.getCode());
    }

    @Test
    void save_rechecksControlTypeFromDatabaseEachRequest() {
        stubServer("S1");
        CdcServerConfig compatible = config("C1", "auto-create-table", "true", "1", "SWITCH");
        CdcServerConfig changed = config("C1", "auto-create-table", "false", "1", "TEXT");
        when(cdcServerConfigMapper.selectById("C1")).thenReturn(compatible, changed);
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service.save(request(item("C1", "false")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "true"))));

        assertEquals(ServerConfigErrorCode.CONFIG_NOT_EDITABLE, ex.getCode());
        verify(cdcServerConfigMapper, times(1)).update(eq(null), any(LambdaUpdateWrapper.class));
    }

    @Test
    void save_valueFormatInvalid_shouldThrowValueFormatInvalid() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "snapshotBatchSize", "150", "1", "INTEGER"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "abc"))));

        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, ex.getCode());
    }

    @Test
    void save_updateAffectsZeroRows_shouldThrowSaveFailed() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "true"))));

        assertEquals(ServerConfigErrorCode.SAVE_FAILED, ex.getCode());
    }

    @Test
    void save_updateAffectsMoreThanOneRow_shouldThrowSaveFailed() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(2);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "true"))));

        assertEquals(ServerConfigErrorCode.SAVE_FAILED, ex.getCode());
    }

    @Test
    void save_dbException_shouldWrapIntoSaveFailed() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class)))
                .thenThrow(new RuntimeException("ORA-xxxx"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "true"))));

        assertEquals(ServerConfigErrorCode.SAVE_FAILED, ex.getCode());
    }

    @Test
    void save_midBatchFailure_shouldAbortWholeBatch() {
        stubServer("S1");
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(config("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(config("C2", "snapshotBatchSize", "150", "1", "INTEGER"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save(request(item("C1", "false"), item("C2", "abc"))));

        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, ex.getCode());
        verify(cdcServerConfigMapper).update(any(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void save_shouldBeTransactionalWithRollbackForException() throws Exception {
        Method method = ServerConfigServiceImpl.class.getMethod("save", ServerConfigSaveRequest.class);
        Transactional tx = method.getAnnotation(Transactional.class);
        assertNotNull(tx);
        assertEquals(1, tx.rollbackFor().length);
        assertEquals(Exception.class, tx.rollbackFor()[0]);
    }

    private static String findParamValue(LambdaUpdateWrapper<CdcServerConfig> wrapper) {
        for (Object value : wrapper.getParamNameValuePairs().values()) {
            if (value instanceof String && !"C1".equals(value)) {
                return (String) value;
            }
        }
        return null;
    }

    private static String readLastSql(LambdaQueryWrapper<CdcServerConfig> wrapper) {
        try {
            Field field = AbstractWrapper.class.getDeclaredField("lastSql");
            field.setAccessible(true);
            SharedString shared = (SharedString) field.get(wrapper);
            return shared == null ? "" : shared.getStringValue();
        } catch (Exception e) {
            throw new AssertionError("无法读取 wrapper lastSql", e);
        }
    }
}
