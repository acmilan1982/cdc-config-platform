package com.bsoft.cdcconfig.monitor.zookeeper.snapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单次请求内从配置库三表一致性只读快照读取的数据。CLOB 已完整读为独立字符串，
 * 不持有 JDBC/CLOB 对象。
 */
public class ConfigSnapshot {

    private final List<ClientRow> clients;
    private final List<DataSourceRow> dataSources;
    private final List<SubscribeRow> subscriptions;

    public ConfigSnapshot(List<ClientRow> clients, List<DataSourceRow> dataSources, List<SubscribeRow> subscriptions) {
        this.clients = clients == null
                ? Collections.<ClientRow>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(clients));
        this.dataSources = dataSources == null
                ? Collections.<DataSourceRow>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(dataSources));
        this.subscriptions = subscriptions == null
                ? Collections.<SubscribeRow>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(subscriptions));
    }

    public List<ClientRow> getClients() {
        return clients;
    }

    public List<DataSourceRow> getDataSources() {
        return dataSources;
    }

    public List<SubscribeRow> getSubscriptions() {
        return subscriptions;
    }

    public static final class ClientRow {
        private final String clientId;
        private final String dataSourceId;
        private final String fgActive;
        private final String clientDesc;

        public ClientRow(String clientId, String dataSourceId, String fgActive, String clientDesc) {
            this.clientId = clientId;
            this.dataSourceId = dataSourceId;
            this.fgActive = fgActive;
            this.clientDesc = clientDesc;
        }

        public String getClientId() {
            return clientId;
        }

        public String getDataSourceId() {
            return dataSourceId;
        }

        public String getClientDesc() {
            return clientDesc;
        }

        public String getFgActive() {
            return fgActive;
        }
    }

    public static final class DataSourceRow {
        private final String id;
        private final String fgActive;
        private final String category;
        private final String name;
        private final String org;
        private final String type;
        private final String host;
        private final String port;
        private final String serviceName;
        private final String userName;
        private final String password;

        public DataSourceRow(String id, String fgActive, String category, String name, String org,
                             String type, String host, String port, String serviceName,
                             String userName, String password) {
            this.id = id;
            this.fgActive = fgActive;
            this.category = category;
            this.name = name;
            this.org = org;
            this.type = type;
            this.host = host;
            this.port = port;
            this.serviceName = serviceName;
            this.userName = userName;
            this.password = password;
        }

        public String getId() {
            return id;
        }

        public String getFgActive() {
            return fgActive;
        }

        public String getCategory() {
            return category;
        }

        public String getName() {
            return name;
        }

        public String getOrg() {
            return org;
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
    }

    public static final class SubscribeRow {
        private final String dataSubId;
        private final String fgActive;
        private final String dataFromSourceId;
        private final String dataToSourceId;
        private final String dataSourceTable;

        public SubscribeRow(String dataSubId, String fgActive, String dataFromSourceId,
                            String dataToSourceId, String dataSourceTable) {
            this.dataSubId = dataSubId;
            this.fgActive = fgActive;
            this.dataFromSourceId = dataFromSourceId;
            this.dataToSourceId = dataToSourceId;
            this.dataSourceTable = dataSourceTable;
        }

        public String getDataSubId() {
            return dataSubId;
        }

        public String getFgActive() {
            return fgActive;
        }

        public String getDataFromSourceId() {
            return dataFromSourceId;
        }

        public String getDataToSourceId() {
            return dataToSourceId;
        }

        public String getDataSourceTable() {
            return dataSourceTable;
        }
    }
}
