package com.senzhi.community.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import com.senzhi.community.mapper.AnnouncementMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 平台公告：游客可浏览，仅管理员可维护，删除为逻辑删除 */
@Service
public class AnnouncementService {

    private final AnnouncementMapper mapper;

    public AnnouncementService(AnnouncementMapper mapper) {
        this.mapper = mapper;
    }

    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        return PageResult.of(p, () -> mapper.count(p), page -> mapper.page(p));
    }

    @OpLog(value = "发布公告", bizType = "ANNOUNCEMENT")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.requireAdmin("仅管理员可维护公告");
        Map<String, Object> a = fill(new HashMap<>(), body);
        a.put("createdBy", me.getId());
        a.put("publishedAt", new Date());
        mapper.insert(a);
        return ((Number) a.get("id")).longValue();
    }

    @OpLog(value = "修改公告", bizType = "ANNOUNCEMENT")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        Current.requireAdmin("仅管理员可维护公告");
        Map<String, Object> a = fill(new HashMap<>(), body);
        a.put("id", id);
        // 修改后的公告按新发布时间展示
        a.put("publishedAt", new Date());
        if (mapper.update(a) == 0) {
            throw BizException.notFound("公告不存在");
        }
    }

    private Map<String, Object> fill(Map<String, Object> a, Map<String, Object> body) {
        String title = Queries.require(PostService.str(body.get("title")), "公告标题");
        if (title.length() > 128) {
            throw BizException.badRequest("公告标题不能超过128个字符");
        }
        a.put("title", title);
        a.put("content", Queries.require(PostService.str(body.get("content")), "公告内容"));
        return a;
    }

    @OpLog(value = "删除公告", bizType = "ANNOUNCEMENT")
    public void delete(Long id) {
        Current.requireAdmin("仅管理员可维护公告");
        if (mapper.logicDelete(id) == 0) {
            throw BizException.notFound("公告不存在");
        }
    }

    @OpLog(value = "批量删除公告", bizType = "ANNOUNCEMENT")
    public BatchResult batchDelete(List<Long> ids) {
        Current.requireAdmin("仅管理员可维护公告");
        return BatchResult.run(ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }
}
