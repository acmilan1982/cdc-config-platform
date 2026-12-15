package com.bsoft.cdcconfig.common.kafka;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 公共 Kafka 连接配置，绑定服务器外置配置文件中的 cdc.kafka 五项。
 * 为避免遗留环境变量经宽松绑定误启用连接，公共配置仅从非系统环境属性源绑定。
 * 不在字符串表示中输出凭据。
 */
@Component
public class KafkaConnectionProperties {

    public static final String PREFIX = "cdc.kafka";
    public static final String DEFAULT_SECURITY_PROTOCOL = "SASL_PLAINTEXT";
    public static final String DEFAULT_SASL_MECHANISM = "PLAIN";

    private final String bootstrapServers;
    private final String securityProtocol;
    private final String saslMechanism;
    private final String username;
    private final String password;

    @Autowired
    public KafkaConnectionProperties(Environment environment) {
        if (!(environment instanceof ConfigurableEnvironment)) {
            throw new IllegalStateException("无法从当前 Environment 绑定 cdc.kafka 配置");
        }
        BindValues values = new BindValues();
        Bindable<BindValues> bindable = Bindable.ofInstance(values);
        Binder binder = new Binder(
                ConfigurationPropertySources.from(
                        bindablePropertySources((ConfigurableEnvironment) environment)),
                new PropertySourcesPlaceholdersResolver(environment));
        binder.bind(PREFIX, bindable);
        this.bootstrapServers = values.bootstrapServers;
        this.securityProtocol = values.securityProtocol;
        this.saslMechanism = values.saslMechanism;
        this.username = values.username;
        this.password = values.password;
    }

    private KafkaConnectionProperties(String bootstrapServers,
                                      String securityProtocol,
                                      String saslMechanism,
                                      String username,
                                      String password) {
        this.bootstrapServers = bootstrapServers;
        this.securityProtocol = securityProtocol;
        this.saslMechanism = saslMechanism;
        this.username = username;
        this.password = password;
    }

    public static KafkaConnectionProperties of(String bootstrapServers,
                                               String securityProtocol,
                                               String saslMechanism,
                                               String username,
                                               String password) {
        return new KafkaConnectionProperties(bootstrapServers, securityProtocol,
                saslMechanism, username, password);
    }

    private static List<PropertySource<?>> bindablePropertySources(
            ConfigurableEnvironment environment) {
        List<PropertySource<?>> sources = new ArrayList<>();
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (source instanceof SystemEnvironmentPropertySource) {
                continue;
            }
            if (ConfigurationPropertySources.isAttachedConfigurationPropertySource(source)) {
                continue;
            }
            sources.add(source);
        }
        return sources;
    }

    public String getBootstrapServers() { return bootstrapServers; }

    public String getSecurityProtocol() { return securityProtocol; }

    public String getSaslMechanism() { return saslMechanism; }

    public String getUsername() { return username; }

    public String getPassword() { return password; }

    public boolean isBootstrapConfigured() {
        return bootstrapServers != null && !bootstrapServers.trim().isEmpty();
    }

    @Override
    public String toString() {
        return "KafkaConnectionProperties{bootstrapServersConfigured=" + isBootstrapConfigured()
                + ", securityProtocol='" + securityProtocol + "', saslMechanism='"
                + saslMechanism + "', username='***', password='***'}";
    }

    static final class BindValues {

        private String bootstrapServers = "";
        private String securityProtocol = DEFAULT_SECURITY_PROTOCOL;
        private String saslMechanism = DEFAULT_SASL_MECHANISM;
        private String username = "";
        private String password = "";

        public String getBootstrapServers() { return bootstrapServers; }

        public void setBootstrapServers(String bootstrapServers) {
            this.bootstrapServers = bootstrapServers;
        }

        public String getSecurityProtocol() { return securityProtocol; }

        public void setSecurityProtocol(String securityProtocol) {
            this.securityProtocol = securityProtocol;
        }

        public String getSaslMechanism() { return saslMechanism; }

        public void setSaslMechanism(String saslMechanism) {
            this.saslMechanism = saslMechanism;
        }

        public String getUsername() { return username; }

        public void setUsername(String username) { this.username = username; }

        public String getPassword() { return password; }

        public void setPassword(String password) { this.password = password; }
    }
}
