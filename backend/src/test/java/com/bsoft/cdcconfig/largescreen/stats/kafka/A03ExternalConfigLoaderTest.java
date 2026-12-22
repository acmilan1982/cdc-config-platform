package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * O2-A 第 4 项离线正反例：仅接受精确核准的隔离 Oracle 目标，
 * 主机/端口/服务/用户名相似但不同的目标全部拒绝，不连接任何真实数据库。
 */
class A03ExternalConfigLoaderTest {

    private static final String APPROVED_URL =
            "jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com";

    @Test
    void acceptsExactApprovedTarget() {
        A03ExternalConfigLoader.OracleEndpoint endpoint =
                A03ExternalConfigLoader.validateDbTarget(APPROVED_URL,
                        A03ExternalConfigLoader.APPROVED_DB_USERNAME, "secret");
        assertEquals("192.168.174.65", endpoint.getHost());
        assertEquals(1521, endpoint.getPort());
        assertEquals("prod.enmotech.com", endpoint.getServiceName());
        assertEquals(APPROVED_URL, endpoint.canonicalUrl());
    }

    @Test
    void rejectsSimilarButWrongUrls() {
        String[] wrongUrls = {
                null,
                "",
                " ",
                " " + APPROVED_URL,
                APPROVED_URL + " ",
                "jdbc:oracle:thin:@//192.168.174.66:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@//10.0.0.65:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@//192.168.174.650:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@//192.168.174.65:1522/prod.enmotech.com",
                "jdbc:oracle:thin:@//192.168.174.65:01521/prod.enmotech.com",
                "jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com.evil",
                "jdbc:oracle:thin:@//192.168.174.65:1521/PROD.ENMOTECH.COM",
                "jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com/extra",
                "jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com?x=1",
                "jdbc:oracle:thin:@192.168.174.65:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@(DESCRIPTION=(ADDRESS=(HOST=192.168.174.65)(PORT=1521))"
                        + "(CONNECT_DATA=(SERVICE_NAME=prod.enmotech.com)))",
                "jdbc:oracle:oci:@//192.168.174.65:1521/prod.enmotech.com",
                "jdbc:oracle:thin:CDC/CDC@//192.168.174.65:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@//192.168.174.65.evil:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@//evil-192.168.174.65:1521/prod.enmotech.com",
                "jdbc:oracle:thin:@//192.168.174.65:1521/prod.enmotech.com\n"
        };
        for (String url : wrongUrls) {
            assertThrows(IllegalArgumentException.class,
                    () -> A03ExternalConfigLoader.validateDbTarget(url,
                            A03ExternalConfigLoader.APPROVED_DB_USERNAME, "secret"),
                    "URL must be rejected: " + url);
        }
    }

    @Test
    void rejectsWrongUserAndBlankPassword() {
        for (String username : new String[]{null, "", "CDC", "lsa03tr01", "LSA03TR01 ",
                " LSA03TR01", "LSA03TR02", "LSA03TR01@prod"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> A03ExternalConfigLoader.validateDbTarget(APPROVED_URL, username, "secret"),
                    "username must be rejected: " + username);
        }
        for (String password : new String[]{null, "", "   ", "\t"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> A03ExternalConfigLoader.validateDbTarget(APPROVED_URL,
                            A03ExternalConfigLoader.APPROVED_DB_USERNAME, password),
                    "password must be rejected");
        }
        assertThrows(IllegalArgumentException.class,
                () -> A03ExternalConfigLoader.validateDbTarget((A03ExternalConfigLoader.DbConfig) null));
        A03ExternalConfigLoader.DbConfig config = loadInMemoryConfig();
        assertEquals(APPROVED_URL, config.getUrl());
        assertFalse(config.toString().contains("s3cr3t-value"),
                "DbConfig.toString must not leak password");
    }

    @Test
    void restrictedPathsMustStayOutsideRepositoryAndUseOwnerOnlyPermissions(
            @TempDir Path tempDir) throws Exception {
        Path insideRepository = java.nio.file.Paths.get("/agent/cdc-config-platform/evidence");
        assertThrows(IllegalArgumentException.class,
                () -> A03ExternalConfigLoader.assertOutsideRepository(insideRepository));
        assertThrows(IllegalArgumentException.class,
                () -> A03ExternalConfigLoader.prepareRestrictedDirectory(insideRepository.toString()));

        Path restrictedDir = tempDir.resolve("restricted");
        Path prepared = A03ExternalConfigLoader.prepareRestrictedDirectory(restrictedDir.toString());
        assertEquals("rwx------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(prepared)));
        Path file = prepared.resolve("credential.txt");
        A03ExternalConfigLoader.writeRestrictedFile(file, "line=value\n");
        assertEquals("rw-------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertEquals("line=value\n", A03ExternalConfigLoader.readRestrictedFile(file));

        Path broadFile = prepared.resolve("broad.txt");
        Files.write(broadFile, "x=1\n".getBytes(StandardCharsets.UTF_8));
        Files.setPosixFilePermissions(broadFile, PosixFilePermissions.fromString("rw-r--r--"));
        assertThrows(IllegalArgumentException.class,
                () -> A03ExternalConfigLoader.readRestrictedFile(broadFile));
        assertTrue(Files.exists(file));
    }

    private static A03ExternalConfigLoader.DbConfig loadInMemoryConfig() {
        // 通过反射不可行，直接验证 loadDbConfig 的同一校验路径需要文件；
        // 这里用受限文件读取走完整加载链路，文件放在仓库外临时目录。
        try {
            Path dir = Files.createTempDirectory("a03-db-config-")
                    .toAbsolutePath().normalize();
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
            Path file = dir.resolve("db.properties");
            String content = "a03it.db.url=" + APPROVED_URL + "\n"
                    + "a03it.db.username=" + A03ExternalConfigLoader.APPROVED_DB_USERNAME + "\n"
                    + "a03it.db.password=s3cr3t-value\n";
            A03ExternalConfigLoader.writeRestrictedFile(file, content);
            try {
                return A03ExternalConfigLoader.loadDbConfig(file.toString());
            } finally {
                Files.deleteIfExists(file);
                Files.deleteIfExists(dir);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load in-memory DB config: "
                    + e.getClass().getSimpleName(), e);
        }
    }
}
