package com.bsoft.cdcconfig.monitor.zookeeper.support;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ZK 上报文本脱敏：保留正常多行诊断、可公开错误类别与错误码，
 * 遮蔽凭据、连接串、原始 SQL、异常堆栈及敏感日志片段。
 */
public final class MonitorTextMasker {

    private static final String OMITTED_EXCEPTION = "[异常详情已脱敏]";
    private static final String OMITTED_STACK = "[异常位置已省略]";
    private static final String OMITTED_CONNECTION = "[连接串已脱敏]";
    private static final String OMITTED_CREDENTIAL = "[凭据已脱敏]";
    private static final String OMITTED_SQL = "[SQL 已脱敏]";

    private static final Pattern STACK_FRAME = Pattern.compile(
            "^\\s*(?:at\\s+[\\w$.<>]+\\s*\\([^)]*\\)|\\.\\.\\.\\s*\\d+\\s+more)\\s*$");
    private static final Pattern EXCEPTION_LINE = Pattern.compile(
            "^\\s*(?:Caused by:\\s*|Suppressed:\\s*)?((?:[A-Za-z_$][\\w$]*\\.)*[A-Z][\\w$]*(?:Exception|Error|Throwable))"
                    + "(?::\\s*(.*))?\\s*$");
    private static final Pattern ORA_CODE = Pattern.compile("(?i)\\bora-\\d{5}\\b");
    private static final Pattern JDBC_TOKEN = Pattern.compile("(?i)jdbc:[^\\s,;\"']+");
    private static final Pattern ORACLE_THIN_TOKEN = Pattern.compile("(?i)oracle:thin:[^\\s,;\"']+");
    private static final Pattern URL_CREDENTIALS = Pattern.compile("(?i)//[^\\s/@:]+:[^\\s/@]+@[^\\s,;\"']+");
    private static final Pattern USER_PASS_AT = Pattern.compile(
            "(?i)\\b[A-Za-z0-9_.$#-]+/[A-Za-z0-9_.$#!@-]+@[^\\s,;\"']+");
    private static final Pattern AUTHORIZATION = Pattern.compile(
            "(?i)(authorization\\s*[:=]\\s*)(?:bearer\\s+)?[^\\s,;]+");
    private static final Pattern CREDENTIAL_KV = Pattern.compile(
            "(?i)([\"']?(?:password|passwd|pwd|secret|token|access[_-]?token|api[_-]?key|"
                    + "username|user(?:Name)?|用户名|账号|密码|口令)[\"']?\\s*[:=：]\\s*)"
                    + "(\"[^\"]*\"|'[^']*'|[^\\s,;]+)");
    private static final Pattern HOST_PORT_SERVICE = Pattern.compile(
            "(?i)\\b(?:(?:\\d{1,3}\\.){3}\\d{1,3}|[a-z][a-z0-9.-]*):\\d{1,5}(?:/[\\w.$-]+)?");
    private static final Pattern SQL_START = Pattern.compile(
            "(?i)\\b(?:SELECT|INSERT\\s+INTO|UPDATE\\s+[\\w.$]+\\s+SET|DELETE\\s+FROM|MERGE\\s+INTO|"
                    + "CREATE\\s+(?:TABLE|VIEW|INDEX|USER)|ALTER\\s+(?:TABLE|USER|SYSTEM)|"
                    + "DROP\\s+(?:TABLE|VIEW|INDEX|USER)|TRUNCATE\\s+TABLE|WITH\\s+[\\w$]+\\s+AS)\\b");
    private static final Pattern SQL_CONTINUATION = Pattern.compile(
            "(?i)^\\s*(?:FROM|WHERE|AND|OR|JOIN|INNER\\s+JOIN|LEFT\\s+JOIN|RIGHT\\s+JOIN|"
                    + "OUTER\\s+JOIN|ORDER\\s+BY|GROUP\\s+BY|HAVING|LIMIT|OFFSET|UNION|SET|"
                    + "VALUES|ON|AS|\\(|\\)|,|[\\w$]+\\s*,|[\\w$]+\\.)");
    private static final Pattern TNS_START = Pattern.compile("(?i)\\(DESCRIPTION\\s*=");

    private MonitorTextMasker() {
    }

    public static String sanitize(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String[] lines = text.split("\\r?\\n", -1);
        StringBuilder result = new StringBuilder(text.length());
        boolean inSql = false;
        int tnsDepth = 0;
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                result.append('\n');
            }
            String line = lines[i];
            if (tnsDepth > 0) {
                result.append(OMITTED_CONNECTION);
                tnsDepth = Math.max(0, tnsDepth + parenBalance(line));
                continue;
            }
            if (STACK_FRAME.matcher(line).matches()) {
                result.append(OMITTED_STACK);
                continue;
            }
            Matcher exception = EXCEPTION_LINE.matcher(line);
            if (exception.matches()) {
                result.append(exceptionSummary(exception));
                continue;
            }
            if (inSql) {
                if (SQL_CONTINUATION.matcher(line).find()) {
                    result.append(OMITTED_SQL);
                    if (line.indexOf(';') >= 0) {
                        inSql = false;
                    }
                    continue;
                }
                inSql = false;
            }
            if (line.trim().isEmpty()) {
                result.append(line);
                continue;
            }
            Matcher tns = TNS_START.matcher(line);
            if (tns.find()) {
                result.append(maskInline(line.substring(0, tns.start()))).append(OMITTED_CONNECTION);
                tnsDepth = Math.max(0, parenBalance(line.substring(tns.start())));
                continue;
            }
            Matcher sql = SQL_START.matcher(line);
            if (sql.find()) {
                result.append(maskInline(line.substring(0, sql.start()))).append(OMITTED_SQL);
                inSql = line.indexOf(';', sql.start()) < 0;
                continue;
            }
            result.append(maskInline(line));
        }
        return result.toString();
    }

    private static String exceptionSummary(Matcher exception) {
        String className = exception.group(1);
        int dot = className.lastIndexOf('.');
        String simpleName = dot >= 0 ? className.substring(dot + 1) : className;
        String message = exception.group(2);
        if (message != null) {
            Matcher ora = ORA_CODE.matcher(message);
            if (ora.find()) {
                return simpleName + ": " + ora.group().toUpperCase();
            }
        }
        return simpleName + ": " + OMITTED_EXCEPTION;
    }

    private static String maskInline(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = JDBC_TOKEN.matcher(text).replaceAll(Matcher.quoteReplacement(OMITTED_CONNECTION));
        masked = ORACLE_THIN_TOKEN.matcher(masked).replaceAll(Matcher.quoteReplacement(OMITTED_CONNECTION));
        masked = URL_CREDENTIALS.matcher(masked).replaceAll(Matcher.quoteReplacement(OMITTED_CREDENTIAL));
        masked = USER_PASS_AT.matcher(masked).replaceAll(Matcher.quoteReplacement(OMITTED_CREDENTIAL));
        masked = AUTHORIZATION.matcher(masked).replaceAll("$1***");
        masked = CREDENTIAL_KV.matcher(masked).replaceAll("$1***");
        masked = HOST_PORT_SERVICE.matcher(masked).replaceAll(Matcher.quoteReplacement(OMITTED_CONNECTION));
        return masked;
    }

    private static int parenBalance(String text) {
        int opens = 0;
        int closes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') {
                opens++;
            } else if (c == ')') {
                closes++;
            }
        }
        return opens - closes;
    }
}
