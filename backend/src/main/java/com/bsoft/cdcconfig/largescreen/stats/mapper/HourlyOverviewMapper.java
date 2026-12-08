package com.bsoft.cdcconfig.largescreen.stats.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

/**
 * 小时汇总表原子累加。STAT_HOUR 为上海本地整点，UPDATE_TIME 由调用方显式传入。
 */
@Mapper
public interface HourlyOverviewMapper {

    @Update("MERGE INTO CDC_STATS_HOURLY_OVERVIEW t "
            + "USING (SELECT #{taskCode} AS task_code, #{statHour} AS stat_hour FROM DUAL) s "
            + "ON (t.TASK_CODE = s.task_code AND t.STAT_HOUR = s.stat_hour) "
            + "WHEN MATCHED THEN UPDATE SET "
            + "  TOTAL_COUNT = TOTAL_COUNT + #{increment}, "
            + "  UPDATE_TIME = #{batchTime} "
            + "WHEN NOT MATCHED THEN INSERT ("
            + "  TASK_CODE, STAT_HOUR, TOTAL_COUNT, UPDATE_TIME"
            + ") VALUES ("
            + "  #{taskCode}, #{statHour}, #{increment}, #{batchTime}"
            + ")")
    int mergeIncrement(@Param("taskCode") String taskCode,
                       @Param("statHour") Date statHour,
                       @Param("increment") long increment,
                       @Param("batchTime") Date batchTime);
}
