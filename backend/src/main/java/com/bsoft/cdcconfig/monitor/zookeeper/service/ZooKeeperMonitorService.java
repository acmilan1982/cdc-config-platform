package com.bsoft.cdcconfig.monitor.zookeeper.service;

import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientMonitorResponse;

import java.util.List;

public interface ZooKeeperMonitorService {

    ZooKeeperClientMonitorResponse getClients();

    ZooKeeperClientMonitorResponse getClients(List<String> clientIds);

    boolean isZooKeeperConnected();
}
