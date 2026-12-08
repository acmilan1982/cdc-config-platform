package com.bsoft.cdcconfig.largescreen.stats.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 今日分时趋势点：hour 为上海本地小时（0～23），isCurrent 标记当前小时。
 * 过去及当前小时无数据为 0；未来小时为 null（显式序列化，保留空位）。
 */
public class HourlyTrendVO {

    private Integer hour;
    private Long count;
    private Boolean isCurrent;

    public Integer getHour() { return hour; }
    public void setHour(Integer v) { this.hour = v; }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public Long getCount() { return count; }
    public void setCount(Long v) { this.count = v; }

    @JsonProperty("isCurrent")
    public Boolean getCurrent() { return isCurrent; }
    public void setCurrent(Boolean v) { this.isCurrent = v; }
}
