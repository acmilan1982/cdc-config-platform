package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.CdcConfigPlatformApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.beans.PropertyValue;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.config.TypedStringValue;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.context.MergedContextConfiguration;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 离线定义级回归：验证普通 Spring Boot 测试扫描排除 A03 测试配置，
 * 显式注册路径仍能解析 A03 配置及其 Bean 定义。
 * BeanFactoryPostProcessor 在单例实例化前捕获定义并中止 refresh，不连接外部系统。
 */
class A03ItSpringConfigIsolationTest {

    private static final String A03_CONFIG_BEAN = "a03ItSpringConfig";

    private static final String CONFIGURATION_CLASS_ATTRIBUTE =
            "org.springframework.context.annotation.ConfigurationClassPostProcessor.configurationClass";

    private static final String CONFIGURATION_CLASS_FULL = "full";

    private static final String[] A03_BEAN_NAMES = {
            "dataSource", "transactionManager", "a03MyBatisFaultInterceptor", "sqlSessionFactory",
            "kafkaOffsetMapper", "cumulativeOverviewMapper", "dailyOverviewMapper",
            "hourlyOverviewMapper", "dimCumulativeMapper", "dimDailyMapper", "jdbcTemplate",
            "kafkaStatsResultWriter", "kafkaStatsBatchService"
    };

    @Test
    void normalBootTestScanExcludesA03ConfigurationAndKeepsProductionWriter() throws Exception {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        try {
            ((DefaultListableBeanFactory) context.getBeanFactory())
                    .setAllowBeanDefinitionOverriding(false);
            applyBootTestExcludeFilterCustomizer(context);
            context.register(CdcConfigPlatformApplication.class);
            DefinitionCapture capture = new DefinitionCapture();
            context.addBeanFactoryPostProcessor(capture);
            assertAbortedRefresh(context, capture);
            Map<String, DefinitionSnapshot> definitions = capture.snapshots();

            assertFalse(definitions.containsKey(A03_CONFIG_BEAN),
                    "A03 test configuration must be excluded from normal Spring Boot test scan");
            assertFalse(definitions.containsKey("a03MyBatisFaultInterceptor"),
                    "A03 dedicated bean must be excluded from normal Spring Boot test scan");
            for (Map.Entry<String, DefinitionSnapshot> entry : definitions.entrySet()) {
                assertNotEquals(A03_CONFIG_BEAN, entry.getValue().getFactoryBeanName(),
                        "unexpected bean declared by A03 configuration: " + entry.getKey());
            }

            DefinitionSnapshot writer = definitions.get("kafkaStatsResultWriter");
            assertNotNull(writer, "production KafkaStatsResultWriter definition must remain");
            assertNull(writer.getFactoryMethodName(),
                    "kafkaStatsResultWriter must come from production component, not A03 factory method");
            assertNotNull(writer.getBeanClassName());
            assertTrue(writer.getBeanClassName().endsWith(".algorithm.KafkaStatsResultWriter"),
                    "unexpected kafkaStatsResultWriter class: " + writer.getBeanClassName());

            DefinitionSnapshot batchService = definitions.get("kafkaStatsBatchService");
            assertNotNull(batchService, "production KafkaStatsBatchService definition must remain");
            assertNull(batchService.getFactoryMethodName(),
                    "kafkaStatsBatchService must come from production service, not A03 factory method");
            assertNotNull(batchService.getBeanClassName());
            assertTrue(batchService.getBeanClassName().endsWith(".progress.KafkaStatsBatchService"),
                    "unexpected kafkaStatsBatchService class: " + batchService.getBeanClassName());
        } finally {
            context.close();
        }
    }

    @Test
    void explicitRegistrationPathStillResolvesA03ConfigWriterAndTransactionalService() throws Exception {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        try {
            Supplier<A03ItSpringConfig> failingSupplier = () -> {
                throw new AssertionError(
                        "A03ItSpringConfig must not be instantiated in offline definition check");
            };
            context.registerBean(A03ItSpringConfig.class, failingSupplier);
            DefinitionCapture capture = new DefinitionCapture();
            context.addBeanFactoryPostProcessor(capture);
            assertAbortedRefresh(context, capture);
            Map<String, DefinitionSnapshot> definitions = capture.snapshots();

            DefinitionSnapshot config = definitions.get(A03_CONFIG_BEAN);
            assertNotNull(config, "explicitly registered A03 configuration definition must exist");
            assertNotNull(config.getBeanClassName());
            assertTrue(config.getBeanClassName().startsWith(A03ItSpringConfig.class.getName()),
                    "unexpected A03 configuration class: " + config.getBeanClassName());
            assertEquals(CONFIGURATION_CLASS_FULL,
                    config.getConfigurationClass(),
                    "A03 configuration must keep full proxyBeanMethods ordering semantics");

            for (String beanName : A03_BEAN_NAMES) {
                DefinitionSnapshot definition = definitions.get(beanName);
                assertNotNull(definition, "missing A03 bean definition: " + beanName);
                assertEquals(A03_CONFIG_BEAN, definition.getFactoryBeanName(),
                        "bean must be declared by A03 configuration: " + beanName);
                assertEquals(beanName, definition.getFactoryMethodName(),
                        "unexpected factory method for A03 bean: " + beanName);
            }

            DefinitionSnapshot autoProxyCreator =
                    definitions.get("org.springframework.aop.config.internalAutoProxyCreator");
            assertNotNull(autoProxyCreator, "transaction proxy auto proxy creator definition must exist");
            assertEquals(Boolean.TRUE, autoProxyCreator.getProxyTargetClass(),
                    "@EnableTransactionManagement(proxyTargetClass = true) must force class proxies");

            assertTrue(definitions.containsKey("org.springframework.transaction.config.internalTransactionAdvisor"),
                    "transaction advisor definition must exist");
            assertTrue(definitions.containsKey("transactionInterceptor"),
                    "transaction interceptor definition must exist");
            assertTrue(definitions.containsKey("transactionAttributeSource"),
                    "transaction attribute source definition must exist");
        } finally {
            context.close();
        }
    }

    private static void assertAbortedRefresh(AnnotationConfigApplicationContext context,
                                             DefinitionCapture capture) {
        try {
            context.refresh();
            fail("refresh must abort before singleton instantiation");
        } catch (CaptureAbort expected) {
            assertNotNull(capture.snapshots(), "bean definitions must be captured before abort");
        }
    }

    private static void applyBootTestExcludeFilterCustomizer(ConfigurableApplicationContext context)
            throws Exception {
        Class<?> customizerType = Class.forName(
                "org.springframework.boot.test.context.filter.ExcludeFilterContextCustomizer");
        Constructor<?> constructor = customizerType.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object customizer = constructor.newInstance();
        Method customize = customizerType.getDeclaredMethod("customizeContext",
                ConfigurableApplicationContext.class, MergedContextConfiguration.class);
        customize.setAccessible(true);
        customize.invoke(customizer, context, null);
    }

    private static final class DefinitionCapture implements BeanFactoryPostProcessor {

        private Map<String, DefinitionSnapshot> snapshots;

        @Override
        public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory)
                throws BeansException {
            Map<String, DefinitionSnapshot> captured = new LinkedHashMap<>();
            for (String name : beanFactory.getBeanDefinitionNames()) {
                captured.put(name, DefinitionSnapshot.of(beanFactory.getBeanDefinition(name)));
            }
            this.snapshots = captured;
            throw new CaptureAbort();
        }

        Map<String, DefinitionSnapshot> snapshots() {
            return snapshots;
        }
    }

    private static final class DefinitionSnapshot {

        private final String beanClassName;
        private final String factoryBeanName;
        private final String factoryMethodName;
        private final Boolean proxyTargetClass;
        private final String configurationClass;

        private DefinitionSnapshot(String beanClassName, String factoryBeanName,
                                   String factoryMethodName, Boolean proxyTargetClass,
                                   String configurationClass) {
            this.beanClassName = beanClassName;
            this.factoryBeanName = factoryBeanName;
            this.factoryMethodName = factoryMethodName;
            this.proxyTargetClass = proxyTargetClass;
            this.configurationClass = configurationClass;
        }

        static DefinitionSnapshot of(BeanDefinition definition) {
            Boolean proxyTargetClass = null;
            PropertyValue propertyValue =
                    definition.getPropertyValues().getPropertyValue("proxyTargetClass");
            if (propertyValue != null) {
                Object value = propertyValue.getValue();
                if (value instanceof TypedStringValue) {
                    value = ((TypedStringValue) value).getValue();
                }
                proxyTargetClass = Boolean.valueOf(String.valueOf(value));
            }
            Object configurationClass = definition.getAttribute(CONFIGURATION_CLASS_ATTRIBUTE);
            return new DefinitionSnapshot(definition.getBeanClassName(),
                    definition.getFactoryBeanName(), definition.getFactoryMethodName(),
                    proxyTargetClass,
                    configurationClass == null ? null : String.valueOf(configurationClass));
        }

        String getBeanClassName() {
            return beanClassName;
        }

        String getFactoryBeanName() {
            return factoryBeanName;
        }

        String getFactoryMethodName() {
            return factoryMethodName;
        }

        Boolean getProxyTargetClass() {
            return proxyTargetClass;
        }

        String getConfigurationClass() {
            return configurationClass;
        }
    }

    private static final class CaptureAbort extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }
}
