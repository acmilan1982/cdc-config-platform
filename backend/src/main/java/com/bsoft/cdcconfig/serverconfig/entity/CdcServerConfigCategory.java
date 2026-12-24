package com.bsoft.cdcconfig.serverconfig.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * CDC_SERVER_CONFIG_CATEGORY 中心端配置分类字典实体。
 * 人工维护，本功能只读取。
 */
@TableName("CDC_SERVER_CONFIG_CATEGORY")
public class CdcServerConfigCategory {

    @TableId("CATEGORY_ID")
    private String categoryId;

    @TableField("CATEGORY_NAME")
    private String categoryName;

    @TableField("SORT_NO")
    private Integer sortNo;

    public String getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(String categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public Integer getSortNo() {
        return sortNo;
    }

    public void setSortNo(Integer sortNo) {
        this.sortNo = sortNo;
    }
}
