package com.bsoft.cdcconfig.largescreen.stats.controller;

import com.bsoft.cdcconfig.largescreen.stats.service.LargeScreenService;
import com.bsoft.cdcconfig.largescreen.stats.vo.DashboardVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.HourlyTrendVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LargeScreenController.class)
class LargeScreenControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LargeScreenService largeScreenService;

    @Test
    void dashboardReturnsOk() throws Exception {
        when(largeScreenService.getDashboard()).thenReturn(new DashboardVO());

        mockMvc.perform(get("/api/large-screen/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").exists());
    }

    @Test
    void dashboardContainsRequiredFields() throws Exception {
        DashboardVO vo = new DashboardVO();
        vo.setDataStatus("EMPTY");
        vo.setTitle("Test");
        when(largeScreenService.getDashboard()).thenReturn(vo);

        mockMvc.perform(get("/api/large-screen/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dataStatus").value("EMPTY"))
                .andExpect(jsonPath("$.data.title").value("Test"));
    }

    @Test
    void hourlyPointSerializesIsCurrentAndNullableCount() throws Exception {
        DashboardVO vo = new DashboardVO();
        vo.setDataUpdateTime(null);
        HourlyTrendVO point = new HourlyTrendVO();
        point.setHour(11);
        point.setCurrent(false);
        point.setCount(null);
        vo.setTodayHourlyTrend(Collections.singletonList(point));
        when(largeScreenService.getDashboard()).thenReturn(vo);

        mockMvc.perform(get("/api/large-screen/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todayHourlyTrend[0].hour").value(11))
                .andExpect(jsonPath("$.data.todayHourlyTrend[0].isCurrent").value(false))
                .andExpect(jsonPath("$.data.todayHourlyTrend[0].count").value(nullValue()))
                .andExpect(jsonPath("$.data.dataUpdateTime").value(nullValue()));
    }
}
