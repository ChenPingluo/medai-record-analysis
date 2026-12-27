package com.medai.common.result;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 统一分页响应结构：{ list, total, pageNum, pageSize }。
 *
 * @param <T> 列表元素类型
 */
@Data
@NoArgsConstructor
public class PageResult<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前页数据列表 */
    private List<T> list;
    /** 总记录数 */
    private Long total;
    /** 当前页码 */
    private Long pageNum;
    /** 每页大小 */
    private Long pageSize;

    /**
     * 全参构造器。
     *
     * @param list     当前页列表
     * @param total    总记录数
     * @param pageNum  当前页码
     * @param pageSize 每页大小
     */
    public PageResult(List<T> list, Long total, Long pageNum, Long pageSize) {
        this.list = list;
        this.total = total;
        this.pageNum = pageNum;
        this.pageSize = pageSize;
    }

    /**
     * 静态工厂方法：由列表与分页元数据构建分页结果。
     *
     * @param list     当前页列表
     * @param total    总记录数
     * @param pageNum  当前页码
     * @param pageSize 每页大小
     * @param <T>      元素类型
     * @return 分页结果对象
     */
    public static <T> PageResult<T> of(List<T> list, long total, long pageNum, long pageSize) {
        return new PageResult<>(list, total, pageNum, pageSize);
    }

    /**
     * 静态工厂方法：由 MyBatis-Plus Page 对象直接转换。
     *
     * @param page MyBatis-Plus 分页对象
     * @param <T>  元素类型
     * @return 分页结果对象
     */
    public static <T> PageResult<T> of(Page<T> page) {
        if (page == null) {
            return new PageResult<>(List.of(), 0L, 1L, 10L);
        }
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }
}
