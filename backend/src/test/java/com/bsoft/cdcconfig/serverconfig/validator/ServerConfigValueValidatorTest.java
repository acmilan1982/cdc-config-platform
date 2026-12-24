package com.bsoft.cdcconfig.serverconfig.validator;

import com.bsoft.cdcconfig.common.exception.BusinessException;
import com.bsoft.cdcconfig.serverconfig.exception.ServerConfigErrorCode;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServerConfigValueValidatorTest {

    private static final String DB_TYPES_KEY = "realtime-batch-enabled-database-types";
    private static final String OLD_DB_TYPES_KEY = "realtime-insert-batch-enabled-database-types";

    // ---- boolean：auto-create-table / auto-expand-column-length ----

    @Test
    void booleanKey_validValues_normalized() {
        assertEquals("true", ServerConfigValueValidator.validateAndNormalize("auto-create-table", "true"));
        assertEquals("false", ServerConfigValueValidator.validateAndNormalize("auto-create-table", "false"));
        assertEquals("true", ServerConfigValueValidator.validateAndNormalize("auto-expand-column-length", " true "));
        assertEquals("false", ServerConfigValueValidator.validateAndNormalize("auto-expand-column-length", " false "));
    }

    @Test
    void booleanKey_invalidValues_rejected() {
        assertValueFormatInvalid("auto-create-table", "TRUE");
        assertValueFormatInvalid("auto-create-table", "False");
        assertValueFormatInvalid("auto-create-table", "1");
        assertValueFormatInvalid("auto-create-table", "0");
        assertValueFormatInvalid("auto-create-table", "yes");
        assertValueFormatInvalid("auto-expand-column-length", "TRue");
    }

    // ---- raw-message-storage-strategy ----

    @Test
    void rawMessageStrategy_validValues_normalized() {
        assertEquals("NONE", ServerConfigValueValidator.validateAndNormalize("raw-message-storage-strategy", "NONE"));
        assertEquals("PLAIN", ServerConfigValueValidator.validateAndNormalize("raw-message-storage-strategy", "PLAIN"));
        assertEquals("COMPRESS", ServerConfigValueValidator.validateAndNormalize("raw-message-storage-strategy", "COMPRESS"));
    }

    @Test
    void rawMessageStrategy_invalidValues_rejected() {
        assertValueFormatInvalid("raw-message-storage-strategy", "none");
        assertValueFormatInvalid("raw-message-storage-strategy", "Plain");
        assertValueFormatInvalid("raw-message-storage-strategy", "X");
        // label 不得作为保存值
        assertValueFormatInvalid("raw-message-storage-strategy", "不存储原始消息。");
    }

    // ---- realtime-batch-enabled-database-types ----

    @Test
    void dbTypes_newKey_normalizesToFixedOrderAndDedupe() {
        assertEquals("doris,mysql", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "doris,mysql"));
        assertEquals("doris,mysql", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "mysql,doris"));
        assertEquals("doris,mysql", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "doris, MYSQL ,doris"));
        assertEquals("oracle", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, " ORACLE "));
        assertEquals("doris", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "DORIS"));
        assertEquals("doris,oracle,mysql", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "doris,oracle,mysql"));
        assertEquals("doris,oracle,mysql", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "mysql,oracle,doris"));
        assertEquals("doris,oracle", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "oracle,doris,oracle"));
        assertEquals("oracle,mysql", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, " MYSQL , ORACLE "));
    }

    @Test
    void dbTypes_newKey_invalidOrEmpty_rejected() {
        assertValueFormatInvalid(DB_TYPES_KEY, "postgres");
        assertValueFormatInvalid(DB_TYPES_KEY, "doris,postgres");
        assertValueFormatInvalid(DB_TYPES_KEY, "doris,,");
        assertValueFormatInvalid(DB_TYPES_KEY, ",");
        assertValueFormatInvalid(DB_TYPES_KEY, " , ");
        assertValueEmpty(DB_TYPES_KEY, "");
        assertValueEmpty(DB_TYPES_KEY, "   ");
    }

    @Test
    void dbTypes_oldKey_noLongerSupported() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize(OLD_DB_TYPES_KEY, "doris"));
        assertEquals(ServerConfigErrorCode.CONFIG_KEY_NOT_SUPPORTED, ex.getCode());
    }

    @Test
    void dbTypes_turkishLocale_normalizedWithLocaleRootAndFixedOrder() {
        Locale originalDefault = Locale.getDefault();
        Locale originalDisplay = Locale.getDefault(Locale.Category.DISPLAY);
        Locale originalFormat = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            assertEquals("doris", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, "DORIS"));
            assertEquals("doris", ServerConfigValueValidator.validateAndNormalize(DB_TYPES_KEY, " DoRiS "));
            assertEquals("doris,oracle,mysql", ServerConfigValueValidator.validateAndNormalize(
                    DB_TYPES_KEY, " MYSQL , DORIS , ORACLE "));
            assertEquals("doris,oracle,mysql", ServerConfigValueValidator.validateAndNormalize(
                    DB_TYPES_KEY, "ORACLE,mysql,ORACLE , doris,DORIS"));
            assertEquals("doris,mysql", ServerConfigValueValidator.validateAndNormalize(
                    DB_TYPES_KEY, "MySQL,doris,MYSQL"));
            assertValueFormatInvalid(DB_TYPES_KEY, "POSTGRES");
            assertValueFormatInvalid(DB_TYPES_KEY, "DORIS,POSTGRES");
            assertValueFormatInvalid(DB_TYPES_KEY, "DORIS,,");
        } finally {
            Locale.setDefault(originalDefault);
            Locale.setDefault(Locale.Category.DISPLAY, originalDisplay);
            Locale.setDefault(Locale.Category.FORMAT, originalFormat);
        }
    }

    // ---- snapshotBatchSize ----

    @Test
    void snapshotBatchSize_validValues_normalized() {
        assertEquals("100", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", "100"));
        assertEquals("150", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", "150"));
        assertEquals("399", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", "399"));
        assertEquals("500", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", "500"));
        assertEquals("100", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", "0100"));
        assertEquals("150", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", " 150 "));
        assertEquals("500", ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", "0500"));
    }

    @Test
    void snapshotBatchSize_invalidValues_rejected() {
        assertValueFormatInvalid("snapshotBatchSize", "99");
        assertValueFormatInvalid("snapshotBatchSize", "501");
        assertValueFormatInvalid("snapshotBatchSize", "10000");
        assertValueFormatInvalid("snapshotBatchSize", "0");
        assertValueFormatInvalid("snapshotBatchSize", "-5");
        assertValueFormatInvalid("snapshotBatchSize", "+100");
        assertValueFormatInvalid("snapshotBatchSize", "1e2");
        assertValueFormatInvalid("snapshotBatchSize", "1E2");
        assertValueFormatInvalid("snapshotBatchSize", "100.5");
        assertValueFormatInvalid("snapshotBatchSize", "100.0");
        assertValueFormatInvalid("snapshotBatchSize", "abc");
        assertValueFormatInvalid("snapshotBatchSize", "100f");
        assertValueFormatInvalid("snapshotBatchSize", "2147483648");
        assertValueFormatInvalid("snapshotBatchSize", "9999999999999999999999999999999999999999");
    }

    @Test
    void snapshotBatchSize_emptyValue_rejectedAsValueEmpty() {
        assertValueEmpty("snapshotBatchSize", "");
        assertValueEmpty("snapshotBatchSize", "   ");
    }

    @Test
    void snapshotBatchSize_longerThan64_rejectedAsLengthExceeded() {
        String longValue = repeat("9", 65);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize("snapshotBatchSize", longValue));
        assertEquals(ServerConfigErrorCode.VALUE_LENGTH_EXCEEDED, ex.getCode());
    }

    // ---- tableRowDeleteStrategy ----

    @Test
    void tableDeleteStrategy_validValues_normalized() {
        assertEquals("DELETE", ServerConfigValueValidator.validateAndNormalize("tableRowDeleteStrategy", "DELETE"));
        assertEquals("DELETE_FLAG", ServerConfigValueValidator.validateAndNormalize("tableRowDeleteStrategy", "DELETE_FLAG"));
    }

    @Test
    void tableDeleteStrategy_invalidValues_rejected() {
        assertValueFormatInvalid("tableRowDeleteStrategy", "delete");
        assertValueFormatInvalid("tableRowDeleteStrategy", "Delete_Flag");
        assertValueFormatInvalid("tableRowDeleteStrategy", "FLAG");
        assertValueFormatInvalid("tableRowDeleteStrategy", "慎用");
    }

    // ---- unknown key / generic rules ----

    @Test
    void unknownKey_rejectedAsConfigKeyNotSupported() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize("monitor-metric-topic-name", "cdc-metric"));
        assertEquals(ServerConfigErrorCode.CONFIG_KEY_NOT_SUPPORTED, ex.getCode());
    }

    @Test
    void blankValue_rejectedAsValueEmpty() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize("auto-create-table", "   "));
        assertEquals(ServerConfigErrorCode.VALUE_EMPTY, ex.getCode());
    }

    @Test
    void valueLongerThan64_rejectedAsValueLengthExceeded() {
        String longValue = repeat("t", 65);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize("auto-create-table", longValue));
        assertEquals(ServerConfigErrorCode.VALUE_LENGTH_EXCEEDED, ex.getCode());
    }

    private static void assertValueFormatInvalid(String key, String value) {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize(key, value));
        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, ex.getCode());
    }

    private static void assertValueEmpty(String key, String value) {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServerConfigValueValidator.validateAndNormalize(key, value));
        assertEquals(ServerConfigErrorCode.VALUE_EMPTY, ex.getCode());
    }

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(s);
        }
        return sb.toString();
    }
}
