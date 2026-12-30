package com.bsoft.cdcconfig.monitor.zookeeper.source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单个源库异步任务的不可变输入：仅包含该源库必要的配置参数与订阅表原文。
 */
public final class SourceTaskInput {

    private final String dataSourceId;
    private final String type;
    private final String host;
    private final String port;
    private final String serviceName;
    private final String userName;
    private final String password;
    private final List<SubscriptionInput> subscriptions;

    public SourceTaskInput(String dataSourceId, String type, String host, String port,
                           String serviceName, String userName, String password,
                           List<SubscriptionInput> subscriptions) {
        this.dataSourceId = dataSourceId;
        this.type = type;
        this.host = host;
        this.port = port;
        this.serviceName = serviceName;
        this.userName = userName;
        this.password = password;
        this.subscriptions = subscriptions == null
                ? Collections.<SubscriptionInput>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(subscriptions));
    }

    public String getDataSourceId() {
        return dataSourceId;
    }

    public String getType() {
        return type;
    }

    public String getHost() {
        return host;
    }

    public String getPort() {
        return port;
    }

    public String getServiceName() {
        return serviceName;
    }

    public String getUserName() {
        return userName;
    }

    public String getPassword() {
        return password;
    }

    public List<SubscriptionInput> getSubscriptions() {
        return subscriptions;
    }

    public static final class SubscriptionInput {

        private final String subscriptionId;
        private final String dataSourceTable;

        public SubscriptionInput(String subscriptionId, String dataSourceTable) {
            this.subscriptionId = subscriptionId;
            this.dataSourceTable = dataSourceTable;
        }

        public String getSubscriptionId() {
            return subscriptionId;
        }

        public String getDataSourceTable() {
            return dataSourceTable;
        }
    }
}
