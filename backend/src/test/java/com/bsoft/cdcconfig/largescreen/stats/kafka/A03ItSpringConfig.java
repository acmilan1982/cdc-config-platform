package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaStatsResultWriter;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchService;
import com.bsoft.cdcconfig.largescreen.stats.mapper.CumulativeOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DailyOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DimCumulativeMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DimDailyMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.HourlyOverviewMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.KafkaOffsetMapper;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;

/**
 * A03 真实事务集成测试的最小非 Web Spring 配置。
 * 仅装配隔离 Schema 数据源、事务管理器、MyBatis 会话工厂、六个 Mapper、
 * 真实 KafkaStatsResultWriter 与真实 KafkaStatsBatchService（Spring 事务代理）；
 * 不注册 Web、启动监听器、正式配置加载器或任何自动启动的消费者。
 */
@TestConfiguration
@EnableTransactionManagement(proxyTargetClass = true)
public class A03ItSpringConfig {

    private static final int MAX_POOL_SIZE = 4;
    private static final long CONNECTION_TIMEOUT_MS = 10_000L;

    private final A03ExternalConfigLoader.DbConfig dbConfig;
    private final A03MyBatisFaultInterceptor faultInterceptor;

    public A03ItSpringConfig(A03ExternalConfigLoader.DbConfig dbConfig,
                             A03MyBatisFaultInterceptor faultInterceptor) {
        if (dbConfig == null) {
            throw new IllegalArgumentException("dbConfig is null");
        }
        if (faultInterceptor == null) {
            throw new IllegalArgumentException("faultInterceptor is null");
        }
        A03ExternalConfigLoader.validateDbTarget(dbConfig);
        if (!A03ExternalConfigLoader.APPROVED_DB_USERNAME.equals(dbConfig.getUsername())) {
            throw new IllegalArgumentException(
                    "A03 IT datasource user must be " + A03ExternalConfigLoader.APPROVED_DB_USERNAME);
        }
        this.dbConfig = dbConfig;
        this.faultInterceptor = faultInterceptor;
    }

    @Bean(destroyMethod = "close")
    public HikariDataSource dataSource() {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("LSA03TR01-A03IT");
        dataSource.setDriverClassName("oracle.jdbc.OracleDriver");
        dataSource.setJdbcUrl(dbConfig.getUrl());
        dataSource.setUsername(dbConfig.getUsername());
        dataSource.setPassword(dbConfig.getPassword());
        dataSource.setMaximumPoolSize(MAX_POOL_SIZE);
        dataSource.setMinimumIdle(1);
        dataSource.setConnectionTimeout(CONNECTION_TIMEOUT_MS);
        dataSource.setAutoCommit(true);
        return dataSource;
    }

    @Bean
    public DataSourceTransactionManager transactionManager(DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean
    public A03MyBatisFaultInterceptor a03MyBatisFaultInterceptor() {
        return faultInterceptor;
    }

    @Bean
    public SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        factoryBean.setPlugins(faultInterceptor);
        return factoryBean.getObject();
    }

    @Bean
    public MapperFactoryBean<KafkaOffsetMapper> kafkaOffsetMapper(SqlSessionFactory sqlSessionFactory) {
        return mapperBean(KafkaOffsetMapper.class, sqlSessionFactory);
    }

    @Bean
    public MapperFactoryBean<CumulativeOverviewMapper> cumulativeOverviewMapper(
            SqlSessionFactory sqlSessionFactory) {
        return mapperBean(CumulativeOverviewMapper.class, sqlSessionFactory);
    }

    @Bean
    public MapperFactoryBean<DailyOverviewMapper> dailyOverviewMapper(
            SqlSessionFactory sqlSessionFactory) {
        return mapperBean(DailyOverviewMapper.class, sqlSessionFactory);
    }

    @Bean
    public MapperFactoryBean<HourlyOverviewMapper> hourlyOverviewMapper(
            SqlSessionFactory sqlSessionFactory) {
        return mapperBean(HourlyOverviewMapper.class, sqlSessionFactory);
    }

    @Bean
    public MapperFactoryBean<DimCumulativeMapper> dimCumulativeMapper(
            SqlSessionFactory sqlSessionFactory) {
        return mapperBean(DimCumulativeMapper.class, sqlSessionFactory);
    }

    @Bean
    public MapperFactoryBean<DimDailyMapper> dimDailyMapper(SqlSessionFactory sqlSessionFactory) {
        return mapperBean(DimDailyMapper.class, sqlSessionFactory);
    }

    @Bean
    public JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean
    public KafkaStatsResultWriter kafkaStatsResultWriter(
            CumulativeOverviewMapper cumulativeOverviewMapper,
            DailyOverviewMapper dailyOverviewMapper,
            HourlyOverviewMapper hourlyOverviewMapper,
            DimCumulativeMapper dimCumulativeMapper,
            DimDailyMapper dimDailyMapper) {
        return new KafkaStatsResultWriter(cumulativeOverviewMapper, dailyOverviewMapper,
                hourlyOverviewMapper, dimCumulativeMapper, dimDailyMapper);
    }

    @Bean
    public KafkaStatsBatchService kafkaStatsBatchService(
            KafkaOffsetMapper kafkaOffsetMapper,
            KafkaStatsResultWriter kafkaStatsResultWriter,
            JdbcTemplate jdbcTemplate) {
        return new KafkaStatsBatchService(kafkaOffsetMapper, kafkaStatsResultWriter, jdbcTemplate);
    }

    private static <T> MapperFactoryBean<T> mapperBean(Class<T> mapperType,
                                                       SqlSessionFactory sqlSessionFactory) {
        MapperFactoryBean<T> bean = new MapperFactoryBean<>(mapperType);
        bean.setMapperInterface(mapperType);
        bean.setSqlSessionFactory(sqlSessionFactory);
        return bean;
    }
}
