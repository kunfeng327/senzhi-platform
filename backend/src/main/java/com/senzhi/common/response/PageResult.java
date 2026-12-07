package com.senzhi.common.response;

import java.util.List;

/**
 * 分页结果：{total, pageNum, pageSize, list}
 */
public class PageResult<T> {

    private long total;
    private int pageNum;
    private int pageSize;
    private List<T> list;

    public PageResult() {
    }

    public PageResult(long total, int pageNum, int pageSize, List<T> list) {
        // 删除最后一页全部记录后自动回落到有效页，保留当前筛选条件
        int maxPage = (int) Math.max(1, Math.ceil((double) total / pageSize));
        this.pageNum = Math.min(Math.max(1, pageNum), maxPage);
        this.total = total;
        this.pageSize = pageSize;
        this.list = list;
    }

    /**
     * 分页查询的统一写法：先查总数，再查当前页；
     * 请求页码超出范围时自动回落到有效页，并同步修正 p.pageNum / p.offset。
     */
    @SuppressWarnings("unchecked")
    public static <T> PageResult<T> of(java.util.Map<String, Object> p,
                                       java.util.function.Supplier<Long> counter,
                                       java.util.function.Function<Integer, List<T>> loader) {
        long total = counter.get();
        int pageSize = (int) p.get("pageSize");
        int maxPage = (int) Math.max(1, Math.ceil((double) total / pageSize));
        int page = Math.min(Math.max(1, (int) p.get("pageNum")), maxPage);
        p.put("pageNum", page);
        p.put("offset", (page - 1) * pageSize);
        return new PageResult<>(total, page, pageSize, loader.apply(page));
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public int getPageNum() {
        return pageNum;
    }

    public void setPageNum(int pageNum) {
        this.pageNum = pageNum;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public List<T> getList() {
        return list;
    }

    public void setList(List<T> list) {
        this.list = list;
    }
}
