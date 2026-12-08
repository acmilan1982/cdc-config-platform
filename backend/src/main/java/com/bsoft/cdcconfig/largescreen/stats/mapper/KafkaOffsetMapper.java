package com.bsoft.cdcconfig.largescreen.stats.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

/**
 * 大屏 Kafka 进度表 CDC_STATS_KAFKA_OFFSET 读写。
 * 键为 (TASK_CODE, TOPIC_NAME, PARTITION_ID)，NEXT_OFFSET 为下一待读位置。
 */
@Mapper
public interface KafkaOffsetMapper {

    @Select("SELECT NEXT_OFFSET FROM CDC_STATS_KAFKA_OFFSET "
            + "WHERE TASK_CODE = #{taskCode} AND TOPIC_NAME = #{topic} "
            + "AND PARTITION_ID = #{partition}")
    Long selectNextOffset(@Param("taskCode") String taskCode,
                          @Param("topic") String topic,
                          @Param("partition") int partition);

    /**
     * 主键保护初始化：仅在不存在进度行时插入，返回影响行数（0 或 1）。
     */
    @Insert("INSERT INTO CDC_STATS_KAFKA_OFFSET ("
            + "  TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME"
            + ") SELECT #{taskCode}, #{topic}, #{partition}, #{nextOffset}, SYSDATE, SYSDATE "
            + "FROM DUAL WHERE NOT EXISTS ("
            + "  SELECT 1 FROM CDC_STATS_KAFKA_OFFSET "
            + "  WHERE TASK_CODE = #{taskCode} AND TOPIC_NAME = #{topic} "
            + "  AND PARTITION_ID = #{partition}"
            + ")")
    int insertIfAbsent(@Param("taskCode") String taskCode,
                       @Param("topic") String topic,
                       @Param("partition") int partition,
                       @Param("nextOffset") long nextOffset);

    /**
     * 以预期旧位置为条件推进进度，影响行数必须为 1。
     */
    @Update("UPDATE CDC_STATS_KAFKA_OFFSET SET "
            + "NEXT_OFFSET = #{newOffset}, UPDATE_TIME = #{batchTime} "
            + "WHERE TASK_CODE = #{taskCode} AND TOPIC_NAME = #{topic} "
            + "AND PARTITION_ID = #{partition} AND NEXT_OFFSET = #{oldOffset}")
    int casAdvance(@Param("taskCode") String taskCode,
                   @Param("topic") String topic,
                   @Param("partition") int partition,
                   @Param("oldOffset") long oldOffset,
                   @Param("newOffset") long newOffset,
                   @Param("batchTime") Date batchTime);
}
