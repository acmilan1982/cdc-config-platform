package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订阅表原文严格解析（E24、E27～E29）。逐记录按英文逗号保留空段切分，
 * 先赋从 1 开始的原位置再去首尾空格并跳过空项；收集全部错误；
 * 全部合法后按 (Schema, 表名) 原始大小写二元组去重。
 */
public final class SubscriptionTableParser {

    public static final String FIELD_DATA_SOURCE_TABLE = "DATA_SOURCE_TABLE";

    private SubscriptionTableParser() {
    }

    public static ParseOutcome parse(String sourceId, List<SourceTaskInput.SubscriptionInput> subscriptions) {
        List<SourceModificationErrorVO> errors = new ArrayList<>();
        Map<String, TablePair> pairs = new LinkedHashMap<>();
        if (subscriptions != null) {
            for (SourceTaskInput.SubscriptionInput subscription : subscriptions) {
                if (subscription == null) {
                    continue;
                }
                parseRecord(sourceId, subscription.getSubscriptionId(), subscription.getDataSourceTable(), errors, pairs);
            }
        }
        errors.sort(Comparator
                .comparing(SourceModificationErrorVO::getSubscriptionId,
                        Comparator.nullsFirst(Comparator.<String>naturalOrder()))
                .thenComparing(SourceModificationErrorVO::getPosition,
                        Comparator.nullsFirst(Comparator.<Integer>naturalOrder())));
        List<TablePair> deduped = errors.isEmpty()
                ? Collections.unmodifiableList(new ArrayList<>(pairs.values()))
                : Collections.<TablePair>emptyList();
        return new ParseOutcome(Collections.unmodifiableList(errors), deduped);
    }

    private static void parseRecord(String sourceId, String subscriptionId, String rawTable,
                                    List<SourceModificationErrorVO> errors,
                                    Map<String, TablePair> pairs) {
        if (rawTable == null) {
            errors.add(error(sourceId, subscriptionId, null, "E24", "", "订阅表清单为空"));
            return;
        }
        String[] rawItems = rawTable.split(",", -1);
        boolean hasNonEmptyItem = false;
        for (int i = 0; i < rawItems.length; i++) {
            String item = rawItems[i].trim();
            if (item.isEmpty()) {
                continue;
            }
            hasNonEmptyItem = true;
            int position = i + 1;
            String[] parts = item.split("\\.", -1);
            if (parts.length != 3) {
                errors.add(error(sourceId, subscriptionId, position, "E27",
                        maskExcerpt(sourceId, item), "源表格式错误，应为源库ID.Schema.表名"));
                continue;
            }
            if (!parts[0].trim().equals(sourceId)) {
                errors.add(error(sourceId, subscriptionId, position, "E28",
                        maskExcerpt(sourceId, item), "表项前缀与源库 ID 不匹配"));
                continue;
            }
            String schema = parts[1].trim();
            String table = parts[2].trim();
            if (schema.isEmpty() && table.isEmpty()) {
                errors.add(error(sourceId, subscriptionId, position, "E29",
                        maskExcerpt(sourceId, item), "缺少 Schema 和表名"));
            } else if (schema.isEmpty()) {
                errors.add(error(sourceId, subscriptionId, position, "E29",
                        maskExcerpt(sourceId, item), "缺少 Schema"));
            } else if (table.isEmpty()) {
                errors.add(error(sourceId, subscriptionId, position, "E29",
                        maskExcerpt(sourceId, item), "缺少表名"));
            } else {
                String key = schema.length() + ":" + schema + ":" + table;
                if (!pairs.containsKey(key)) {
                    pairs.put(key, new TablePair(schema, table));
                }
            }
        }
        if (!hasNonEmptyItem) {
            errors.add(error(sourceId, subscriptionId, null, "E24", "", "订阅表清单为空"));
        }
    }

    private static SourceModificationErrorVO error(String sourceId, String subscriptionId, Integer position,
                                                   String code, String excerpt, String reason) {
        return new SourceModificationErrorVO(sourceId, subscriptionId, FIELD_DATA_SOURCE_TABLE,
                position, code, excerpt, reason);
    }

    /**
     * 仅回显确认为当前源库 ID 的首段与空段结构，其余非空段以 *** 脱敏。
     * 无点号、陌生前缀、换行/控制字符或无法辨识的输入不整段回显。
     * 例：S.H. -> S.***.；S1.INVALID -> S1.***；S2.H.T -> ***.***.***。
     */
    static String maskExcerpt(String sourceId, String item) {
        if (item == null || item.indexOf('.') < 0 || hasLineBreakOrControl(item)) {
            return "***";
        }
        String safeSourceId = safeSourceId(sourceId);
        String[] parts = item.split("\\.", -1);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                builder.append('.');
            }
            if (i == 0) {
                if (parts[0].isEmpty()) {
                    continue;
                }
                if (safeSourceId != null && parts[0].trim().equals(safeSourceId)) {
                    builder.append(safeSourceId);
                } else {
                    builder.append("***");
                }
            } else if (!parts[i].isEmpty()) {
                builder.append("***");
            }
        }
        return builder.toString();
    }

    private static String safeSourceId(String sourceId) {
        if (sourceId == null || sourceId.trim().isEmpty() || hasLineBreakOrControl(sourceId)
                || sourceId.indexOf('.') >= 0) {
            return null;
        }
        return sourceId.trim();
    }

    private static boolean hasLineBreakOrControl(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\r' || c == '\n' || Character.isISOControl(c)) {
                return true;
            }
        }
        return false;
    }

    public static final class ParseOutcome {

        private final List<SourceModificationErrorVO> errors;
        private final List<TablePair> pairs;

        ParseOutcome(List<SourceModificationErrorVO> errors, List<TablePair> pairs) {
            this.errors = errors;
            this.pairs = pairs;
        }

        public boolean hasErrors() {
            return !errors.isEmpty();
        }

        public List<SourceModificationErrorVO> getErrors() {
            return errors;
        }

        public List<TablePair> getPairs() {
            return pairs;
        }
    }

    public static final class TablePair {

        private final String schema;
        private final String table;

        public TablePair(String schema, String table) {
            this.schema = schema;
            this.table = table;
        }

        public String getSchema() {
            return schema;
        }

        public String getTable() {
            return table;
        }
    }
}
