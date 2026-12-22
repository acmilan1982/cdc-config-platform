package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.common.kafka.KafkaClientConfigurationException;
import com.bsoft.cdcconfig.common.kafka.KafkaClientPropertiesBuilder;
import com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * 读取仓库外受限配置文件并构造测试用 DB/Kafka 客户端参数；
 * 不打印、不落盘任何口令、JAAS 或全量配置。
 */
public final class A03ExternalConfigLoader {

    public static final String APPROVED_DB_USERNAME = "LSA03TR01";
    public static final String APPROVED_DB_HOST = "192.168.174.65";
    public static final String APPROVED_DB_PORT = ":1521/";
    public static final String APPROVED_DB_SERVICE = "prod.enmotech.com";
    public static final int APPROVED_DB_PORT_NUMBER = 1521;
    private static final String APPROVED_DB_URL =
            "jdbc:oracle:thin:@//" + APPROVED_DB_HOST + ":" + APPROVED_DB_PORT_NUMBER
                    + "/" + APPROVED_DB_SERVICE;

    private static final Path REPOSITORY_ROOT =
            Paths.get("/agent/cdc-config-platform").toAbsolutePath().normalize();

    private static final Set<PosixFilePermission> FORBIDDEN_FILE_PERMISSIONS =
            EnumSet.of(PosixFilePermission.GROUP_READ,
                    PosixFilePermission.GROUP_WRITE,
                    PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ,
                    PosixFilePermission.OTHERS_WRITE,
                    PosixFilePermission.OTHERS_EXECUTE);

    private static final Set<PosixFilePermission> RESTRICTED_DIR_PERMISSIONS =
            PosixFilePermissions.fromString("rwx------");

    private static final Set<PosixFilePermission> RESTRICTED_FILE_PERMISSIONS =
            PosixFilePermissions.fromString("rw-------");

    private A03ExternalConfigLoader() {
    }

    public static final class DbConfig {
        private final String url;
        private final String username;
        private final String password;

        private DbConfig(String url, String username, String password) {
            this.url = url;
            this.username = username;
            this.password = password;
        }

        public String getUrl() { return url; }

        public String getUsername() { return username; }

        public String getPassword() { return password; }

        @Override
        public String toString() {
            return "DbConfig{username='" + username + "', password='***'}";
        }
    }

    public static final class KafkaClientConfig {
        private final String bootstrapServers;
        private final String securityProtocol;
        private final String saslMechanism;
        private final Map<String, Object> clientProperties;

        private KafkaClientConfig(String bootstrapServers,
                                  String securityProtocol,
                                  String saslMechanism,
                                  Map<String, Object> clientProperties) {
            this.bootstrapServers = bootstrapServers;
            this.securityProtocol = securityProtocol;
            this.saslMechanism = saslMechanism;
            this.clientProperties = new HashMap<>(clientProperties);
        }

        public String getBootstrapServers() { return bootstrapServers; }

        public String getSecurityProtocol() { return securityProtocol; }

        public String getSaslMechanism() { return saslMechanism; }

        public Map<String, Object> copyClientProperties() {
            return new HashMap<>(clientProperties);
        }

        @Override
        public String toString() {
            return "KafkaClientConfig{bootstrapServers='" + bootstrapServers
                    + "', securityProtocol='" + securityProtocol
                    + "', saslMechanism='" + saslMechanism + "', credentials='***'}";
        }
    }

    public static final class OracleEndpoint {
        private final String host;
        private final int port;
        private final String serviceName;

        private OracleEndpoint(String host, int port, String serviceName) {
            this.host = host;
            this.port = port;
            this.serviceName = serviceName;
        }

        public String getHost() { return host; }

        public int getPort() { return port; }

        public String getServiceName() { return serviceName; }

        public String canonicalUrl() {
            return "jdbc:oracle:thin:@//" + host + ":" + port + "/" + serviceName;
        }

        @Override
        public String toString() {
            return "OracleEndpoint{host='" + host + "', port=" + port
                    + ", service='" + serviceName + "'}";
        }
    }

    /**
     * 精确解析并核准隔离目标：只接受规范 thin URL 且主机、端口、服务名必须完全一致。
     */
    public static OracleEndpoint parseApprovedDbEndpoint(String url) {
        if (url == null) {
            throw new IllegalArgumentException("DB config url is null");
        }
        if (!APPROVED_DB_URL.equals(url)) {
            throw new IllegalArgumentException(
                    "DB config url does not exactly match approved Oracle endpoint: "
                            + APPROVED_DB_HOST + ":" + APPROVED_DB_PORT_NUMBER
                            + "/" + APPROVED_DB_SERVICE);
        }
        return new OracleEndpoint(APPROVED_DB_HOST, APPROVED_DB_PORT_NUMBER,
                APPROVED_DB_SERVICE);
    }

    public static void validateDbTarget(DbConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("DB config is null");
        }
        validateDbTarget(config.getUrl(), config.getUsername(), config.getPassword());
    }

    public static OracleEndpoint validateDbTarget(String url, String username, String password) {
        OracleEndpoint endpoint = parseApprovedDbEndpoint(url);
        if (!APPROVED_DB_USERNAME.equals(username)) {
            throw new IllegalArgumentException(
                    "DB config username must be exactly " + APPROVED_DB_USERNAME);
        }
        if (password == null || password.trim().isEmpty()) {
            throw new IllegalArgumentException("DB config password is blank");
        }
        return endpoint;
    }

    public static DbConfig loadDbConfig(String path) {
        Path file = requireRestrictedRegularFile(path, "DB config");
        Properties properties = new Properties();
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read DB config file: "
                    + e.getClass().getSimpleName());
        }
        String url = firstNonBlank(properties, "a03it.db.url", "db.url", "oracle.url");
        String username = firstNonBlank(properties, "a03it.db.username", "db.username",
                "oracle.username");
        String password = firstPresent(properties, "a03it.db.password", "db.password",
                "oracle.password");
        if (url == null) {
            throw new IllegalArgumentException("DB config missing url property");
        }
        parseApprovedDbEndpoint(url);
        if (username == null || !APPROVED_DB_USERNAME.equals(username)) {
            throw new IllegalArgumentException("DB config username must be " + APPROVED_DB_USERNAME);
        }
        if (password == null || password.trim().isEmpty()) {
            throw new IllegalArgumentException("DB config missing password property");
        }
        DbConfig config = new DbConfig(url, username, password);
        validateDbTarget(config);
        return config;
    }

    public static KafkaClientConfig loadKafkaConfig(String path) {
        Path file = requireRestrictedRegularFile(path, "Kafka config");
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> loaded;
        try {
            loaded = loader.load("a03itKafkaConfig", new FileSystemResource(file));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load Kafka YAML config: "
                    + e.getClass().getSimpleName());
        }
        if (loaded == null || loaded.isEmpty()) {
            throw new IllegalStateException("Kafka YAML config yielded no property source");
        }
        StandardEnvironment environment = new StandardEnvironment();
        MutablePropertySources sources = environment.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        for (PropertySource<?> source : loaded) {
            sources.addLast(source);
        }

        KafkaConnectionProperties properties;
        Map<String, Object> clientProperties;
        try {
            properties = new KafkaConnectionProperties(environment);
            if (properties.getBootstrapServers() == null
                    || !A03TestMessages.APPROVED_BOOTSTRAP.equals(
                    properties.getBootstrapServers().trim())) {
                throw new IllegalStateException(
                        "Kafka bootstrap-servers does not match approved cluster endpoint");
            }
            if (!KafkaClientPropertiesBuilder.SUPPORTED_SECURITY_PROTOCOL.equals(
                    properties.getSecurityProtocol())) {
                throw new IllegalStateException(
                        "Kafka security protocol does not match approved SASL_PLAINTEXT");
            }
            if (!KafkaClientPropertiesBuilder.SUPPORTED_SASL_MECHANISM.equals(
                    properties.getSaslMechanism())) {
                throw new IllegalStateException(
                        "Kafka SASL mechanism does not match approved PLAIN");
            }
            clientProperties = new KafkaClientPropertiesBuilder().build(properties);
        } catch (KafkaClientConfigurationException e) {
            throw new IllegalStateException("Kafka connection configuration is invalid: "
                    + e.getClass().getSimpleName());
        }
        if (clientProperties.containsKey("group.id")) {
            throw new IllegalStateException("Test Kafka client properties must not contain group.id");
        }
        Object bootstrap = clientProperties.get("bootstrap.servers");
        if (!(bootstrap instanceof String)
                || !A03TestMessages.APPROVED_BOOTSTRAP.equals(((String) bootstrap).trim())) {
            throw new IllegalStateException("Built Kafka bootstrap-servers mismatch");
        }
        Object jaas = clientProperties.get("sasl.jaas.config");
        if (!(jaas instanceof String) || !((String) jaas)
                .startsWith("org.apache.kafka.common.security.plain.PlainLoginModule")) {
            throw new IllegalStateException("Built Kafka JAAS config has unexpected format");
        }
        return new KafkaClientConfig(
                properties.getBootstrapServers().trim(),
                properties.getSecurityProtocol(),
                properties.getSaslMechanism(),
                clientProperties);
    }

    public static Path prepareRestrictedDirectory(String path) {
        if (path == null || path.trim().isEmpty()) {
            throw new IllegalArgumentException("Directory path is blank");
        }
        Path dir = Paths.get(path.trim()).toAbsolutePath().normalize();
        assertOutsideRepository(dir);
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir,
                        PosixFilePermissions.asFileAttribute(RESTRICTED_DIR_PERMISSIONS));
            }
            if (!Files.isDirectory(dir)) {
                throw new IllegalArgumentException("Evidence path is not a directory: " + dir);
            }
            Files.setPosixFilePermissions(dir, RESTRICTED_DIR_PERMISSIONS);
            Set<PosixFilePermission> actual = Files.getPosixFilePermissions(dir);
            if (!actual.equals(RESTRICTED_DIR_PERMISSIONS)) {
                throw new IllegalStateException("Evidence directory permissions are not 0700: " + dir);
            }
            return dir;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to prepare restricted directory: "
                    + e.getClass().getSimpleName());
        }
    }

    public static void writeRestrictedFile(Path file, String content) {
        if (file == null) {
            throw new IllegalArgumentException("file is null");
        }
        Path target = file.toAbsolutePath().normalize();
        assertOutsideRepository(target);
        if (!Files.isDirectory(target.getParent())) {
            throw new IllegalArgumentException("Parent directory does not exist: " + target.getParent());
        }
        try {
            Files.write(target, content == null ? new byte[0] : content.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            Files.setPosixFilePermissions(target, RESTRICTED_FILE_PERMISSIONS);
            Set<PosixFilePermission> actual = Files.getPosixFilePermissions(target);
            for (PosixFilePermission permission : FORBIDDEN_FILE_PERMISSIONS) {
                if (actual.contains(permission)) {
                    throw new IllegalStateException("Evidence file permissions are too broad: " + target);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write restricted file: "
                    + e.getClass().getSimpleName());
        }
    }

    public static String readRestrictedFile(Path file) {
        if (file == null) {
            throw new IllegalArgumentException("file is null");
        }
        Path target = requireRestrictedRegularFile(file.toString(), "Restricted file");
        try {
            return new String(Files.readAllBytes(target), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read restricted file: "
                    + e.getClass().getSimpleName());
        }
    }

    public static void assertOutsideRepository(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("path is null");
        }
        Path candidate = path.toAbsolutePath().normalize();
        if (candidate.startsWith(REPOSITORY_ROOT)) {
            throw new IllegalArgumentException(
                    "Restricted test files must stay outside repository: " + candidate);
        }
    }

    private static Path requireRestrictedRegularFile(String path, String description) {
        if (path == null || path.trim().isEmpty()) {
            throw new IllegalArgumentException(description + " path is blank");
        }
        Path file = Paths.get(path.trim()).toAbsolutePath().normalize();
        assertOutsideRepository(file);
        if (!Files.exists(file)) {
            throw new IllegalArgumentException(description + " file does not exist: " + file);
        }
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException(description + " path is not a regular file: " + file);
        }
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file);
            for (PosixFilePermission permission : FORBIDDEN_FILE_PERMISSIONS) {
                if (permissions.contains(permission)) {
                    throw new IllegalArgumentException(description
                            + " file permissions too broad (group/other access forbidden): " + file);
                }
            }
            if (!permissions.contains(PosixFilePermission.OWNER_READ)) {
                throw new IllegalArgumentException(description + " file is not owner-readable: " + file);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to inspect " + description + " permissions: "
                    + e.getClass().getSimpleName());
        }
        return file;
    }

    private static String firstNonBlank(Properties properties, String... keys) {
        String value = firstPresent(properties, keys);
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String firstPresent(Properties properties, String... keys) {
        for (String key : keys) {
            String value = properties.getProperty(key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
