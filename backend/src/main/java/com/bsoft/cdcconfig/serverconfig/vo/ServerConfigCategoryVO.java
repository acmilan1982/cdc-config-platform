package com.bsoft.cdcconfig.serverconfig.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 配置分类字典响应项（API.md §12.1）。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ServerConfigCategoryVO {

    private String categoryId;

    private String categoryName;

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
