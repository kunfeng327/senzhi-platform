package com.senzhi.area.service;

import com.senzhi.area.entity.Project;
import com.senzhi.area.mapper.OrgMapper;
import com.senzhi.area.mapper.ProjectMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 调查项目。
 * 规则：
 *   - 项目隶属单位；系统管理员可维护全部，单位管理者只能维护本单位项目。
 *   - 项目负责人、成员须属于项目所属单位，或由系统管理员指定。
 *   - 其他单位的人员（含其他单位的管理者）访问项目详情一律 403，保证单位间数据隔离。
 *   - 项目下已有调查任务时不能删除。
 */
@Service
public class ProjectService {

    private static final String DENIED = "系统拒绝非授权操作";

    private final ProjectMapper projectMapper;
    private final OrgMapper orgMapper;

    public ProjectService(ProjectMapper projectMapper, OrgMapper orgMapper) {
        this.projectMapper = projectMapper;
        this.orgMapper = orgMapper;
    }

    /** 管理员看全部；单位管理者看本单位；其他用户只看本人负责的项目 */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.scoped(request, me, "t.leader_id", "t.org_id");
        return PageResult.of(p, () -> projectMapper.count(p), page -> projectMapper.page(p));
    }

    /** 登录用户可选的项目：管理员全部，单位成员看本单位，其他用户为空 */
    public List<Map<String, Object>> options(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.params(request);
        if (!me.isAdmin()) {
            if (me.getOrgId() == null) {
                p.put("hidden", true);
            } else {
                p.put("orgId", me.getOrgId());
            }
        }
        return projectMapper.selectOptions(p);
    }

    /** 项目详情：项目信息、单位名、负责人、成员列表、任务数 */
    public Map<String, Object> detail(Long id) {
        LoginUser me = Current.require();
        Project project = find(id);
        if (!canView(me, project)) {
            throw BizException.forbidden(DENIED);
        }
        List<Map<String, Object>> members = projectMapper.members(id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", project.getId());
        out.put("project_no", project.getProjectNo());
        out.put("org_id", project.getOrgId());
        out.put("name", project.getName());
        out.put("leader_id", project.getLeaderId());
        out.put("description", project.getDescription());
        out.put("start_date", project.getStartDate());
        out.put("end_date", project.getEndDate());
        out.put("status", project.getStatus());
        out.put("created_at", project.getCreatedAt());
        out.put("member_count", members.size());
        out.put("task_count", projectMapper.countTasks(id));
        out.put("members", members);
        out.put("can_manage", canManage(me, project));
        return out;
    }

    @OpLog(value = "新增项目", bizType = "PROJECT")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        if (!me.isAdmin() && !me.isOrgManager()) {
            throw BizException.forbidden("仅系统管理员或单位管理者可维护项目");
        }
        Project project = new Project();
        Long orgId = me.isAdmin() ? AreaSupport.requireNum(body.get("orgId"), "所属单位") : me.getOrgId();
        if (orgId == null) {
            throw BizException.badRequest("当前账号未设置所属单位，无法确定项目所属单位");
        }
        // 单位管理者只能在本单位建项目，所属单位由服务端决定，不信任前端参数
        project.setOrgId(orgId);
        fill(project, body);
        project.setProjectNo(Nos.next("PRJ"));
        String status = AreaSupport.status(body.get("status"), "CLOSED");
        project.setStatus(status == null ? "ACTIVE" : status);
        projectMapper.insert(project);
        replaceMembers(project, userIds(body));
        return project.getId();
    }

    @OpLog(value = "修改项目", bizType = "PROJECT")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        Project project = find(id);
        requireManage(project);
        fill(project, body);
        String status = AreaSupport.status(body.get("status"), "CLOSED");
        if (status != null) {
            project.setStatus(status);
        }
        // 项目不跨单位转移：管理员可通过 body.orgId 调整，并重新校验负责人与成员
        if (body.containsKey("orgId")) {
            Long orgId = AreaSupport.requireNum(body.get("orgId"), "所属单位");
            if (!orgId.equals(project.getOrgId())) {
                projectMapper.deleteMembers(id);
                project.setOrgId(orgId);
                project.setLeaderId(null);
            }
        }
        projectMapper.update(project);
    }

    /** 维护项目成员 {userIds:[...]}：整体替换，负责人自动成为成员 */
    @OpLog(value = "维护项目成员", bizType = "PROJECT")
    @Transactional(rollbackFor = Exception.class)
    public List<Map<String, Object>> saveMembers(Long id, Map<String, Object> body) {
        Project project = find(id);
        requireManage(project);
        replaceMembers(project, userIds(body));
        return projectMapper.members(id);
    }

    /** 逻辑删除；项目下已有调查任务时拒绝 */
    @OpLog(value = "删除项目", bizType = "PROJECT")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Project project = find(id);
        requireManage(project);
        long tasks = projectMapper.countTasks(id);
        if (tasks > 0) {
            throw BizException.conflict("项目下已有 " + tasks + " 个调查任务，不能删除；可先将项目状态改为已结项");
        }
        projectMapper.deleteMembers(id);
        projectMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除项目", bizType = "PROJECT")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDelete(List<Long> ids) {
        return BatchResult.run(ids == null ? List.of() : ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    // ------------------------------------------------------------------

    private void fill(Project project, Map<String, Object> body) {
        String name = AreaSupport.text(body, "name", 64, "项目名称");
        if (name != null) {
            project.setName(name);
        } else if (project.getName() == null) {
            throw BizException.badRequest("项目名称不能为空");
        }
        if (body.containsKey("description")) {
            project.setDescription(AreaSupport.text(body, "description", 500, "项目说明"));
        }
        if (body.containsKey("startDate")) {
            project.setStartDate(date(body.get("startDate"), "开始日期"));
        }
        if (body.containsKey("endDate")) {
            project.setEndDate(date(body.get("endDate"), "结束日期"));
        }
        if (project.getStartDate() != null && project.getEndDate() != null
                && project.getEndDate().compareTo(project.getStartDate()) < 0) {
            throw BizException.badRequest("结束日期不能早于开始日期");
        }
        if (body.containsKey("leaderId")) {
            Long leaderId = AreaSupport.num(body.get("leaderId"), "项目负责人");
            if (leaderId != null) {
                requireMemberOf(project.getOrgId(), leaderId, "项目负责人");
            }
            project.setLeaderId(leaderId);
        }
    }

    private String date(Object value, String label) {
        String text = AreaSupport.str(value);
        if (text == null || text.isEmpty()) {
            return null;
        }
        String day = text.length() > 10 ? text.substring(0, 10) : text;
        try {
            return LocalDate.parse(day).toString();
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest(label + "格式应为 yyyy-MM-dd");
        }
    }

    private List<Long> userIds(Map<String, Object> body) {
        Object raw = body.get("userIds") != null ? body.get("userIds") : body.get("memberIds");
        List<Long> ids = new ArrayList<>();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                Long id = AreaSupport.num(item, "成员");
                if (id != null) {
                    ids.add(id);
                }
            }
        } else if (raw != null) {
            ids.add(AreaSupport.num(raw, "成员"));
        }
        return ids;
    }

    /** 成员须属于项目所属单位，或由系统管理员指定 */
    private void replaceMembers(Project project, List<Long> userIds) {
        Set<Long> wanted = new LinkedHashSet<>(userIds);
        if (project.getLeaderId() != null) {
            wanted.add(project.getLeaderId());
        }
        for (Long userId : wanted) {
            requireMemberOf(project.getOrgId(), userId, "项目成员");
        }
        projectMapper.deleteMembers(project.getId());
        for (Long userId : wanted) {
            projectMapper.insertMember(project.getId(), userId);
        }
    }

    private void requireMemberOf(Long orgId, Long userId, String label) {
        if (orgMapper.countValidMember(orgId, userId) == 0) {
            throw BizException.badRequest(label + "必须是项目所属单位的有效成员（或由系统管理员指定）");
        }
    }

    private boolean canView(LoginUser me, Project project) {
        if (canManage(me, project)) {
            return true;
        }
        if (me.getOrgId() != null && me.getOrgId().equals(project.getOrgId())) {
            return true;
        }
        return projectMapper.members(project.getId()).stream()
                .anyMatch(m -> Long.valueOf(String.valueOf(m.get("user_id"))).equals(me.getId()));
    }

    private boolean canManage(LoginUser me, Project project) {
        return me.isAdmin() || (me.isOrgManager() && me.getOrgId() != null
                && me.getOrgId().equals(project.getOrgId()));
    }

    private void requireManage(Project project) {
        LoginUser me = Current.require();
        if (!canManage(me, project)) {
            throw BizException.forbidden(DENIED);
        }
    }

    private Project find(Long id) {
        Project project = projectMapper.selectById(id);
        if (project == null) {
            throw BizException.notFound("项目不存在");
        }
        return project;
    }
}
