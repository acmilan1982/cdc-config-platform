package com.bsoft.cdcconfig.monitor.zookeeper.vo;

import com.bsoft.cdcconfig.monitor.zookeeper.support.MonitorTime;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ZooKeeperClientMonitorResponse {

    private String refreshedAt;
    private String source;
    private Boolean partialFailure;
    private Boolean zkUnavailable;
    private Boolean selectionReset;
    private List<String> warnings;
    private List<String> clientOptions;
    @JsonInclude(value = JsonInclude.Include.ALWAYS, content = JsonInclude.Include.ALWAYS)
    private Map<String, String> clientDescriptions;
    private List<String> appliedClientIds;
    private List<ZooKeeperClientVO> clients;

    public ZooKeeperClientMonitorResponse() {
        this.refreshedAt = MonitorTime.format(MonitorTime.now());
        this.source = "/bsoft-cdc/clients";
        this.partialFailure = false;
        this.zkUnavailable = false;
        this.selectionReset = false;
        this.warnings = new ArrayList<>();
        this.clientOptions = new ArrayList<>();
        this.clientDescriptions = new LinkedHashMap<>();
        this.appliedClientIds = new ArrayList<>();
        this.clients = new ArrayList<>();
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public String getRefreshedAt() {
        return refreshedAt;
    }

    public void setRefreshedAt(String refreshedAt) {
        this.refreshedAt = refreshedAt;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public Boolean getPartialFailure() {
        return partialFailure;
    }

    public void setPartialFailure(Boolean partialFailure) {
        this.partialFailure = partialFailure;
    }

    public Boolean getZkUnavailable() {
        return zkUnavailable;
    }

    public void setZkUnavailable(Boolean zkUnavailable) {
        this.zkUnavailable = zkUnavailable;
    }

    public Boolean getSelectionReset() {
        return selectionReset;
    }

    public void setSelectionReset(Boolean selectionReset) {
        this.selectionReset = selectionReset;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }

    public List<String> getClientOptions() {
        return clientOptions;
    }

    public void setClientOptions(List<String> clientOptions) {
        this.clientOptions = clientOptions;
    }

    public Map<String, String> getClientDescriptions() {
        return clientDescriptions;
    }

    public void setClientDescriptions(Map<String, String> clientDescriptions) {
        this.clientDescriptions = clientDescriptions == null ? new LinkedHashMap<>() : clientDescriptions;
    }

    public List<String> getAppliedClientIds() {
        return appliedClientIds;
    }

    public void setAppliedClientIds(List<String> appliedClientIds) {
        this.appliedClientIds = appliedClientIds;
    }

    public List<ZooKeeperClientVO> getClients() {
        return clients;
    }

    public void setClients(List<ZooKeeperClientVO> clients) {
        this.clients = clients;
    }

    public void addWarning(String warning) {
        if (this.warnings == null) {
            this.warnings = new ArrayList<>();
        }
        this.warnings.add(warning);
        this.partialFailure = true;
    }
}
