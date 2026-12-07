package com.senzhi.area.service;

import com.senzhi.area.entity.AreaBoundaryVersion;
import com.senzhi.area.entity.WorkArea;
import com.senzhi.area.mapper.AreaMapper;
import com.senzhi.area.mapper.BoundaryVersionMapper;
import com.senzhi.area.mapper.OrgMapper;
import com.senzhi.area.mapper.ZoneMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.GeoUtil;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 作业区（测区）。
 * 规则：
 *   - 可见范围：系统管理员看全部；属于单位的用户看本单位；其他登录用户不可见。
 *   - 维护权限：系统管理员或本单位管理者；负责人必须是本单位有效成员或系统管理员。
 *   - 新建必须带有效边界（坐标合法、面积有效、无自交、类型一致），并生成版本 1。
 *   - 边界变更生成新版本并写入 area_boundary_version，不改动任务计划快照（task_plan_version）。
 *   - 停用不影响历史任务的空间证据；有执行记录（任务、观察、样本）的作业区不能删除。
 *   - 详细位置受权限控制：非本单位、非管理员只能看到行政区与保留 2 位小数的模糊中心。
 */
@Service
public class AreaService {

    static final String AREA_TYPE = "AREA";
    static final String ZONE_TYPE = "ZONE";
    private static final String DENIED = "系统拒绝非授权操作";

    private final AreaMapper areaMapper;
    private final ZoneMapper zoneMapper;
    private final BoundaryVersionMapper versionMapper;
    private final OrgMapper orgMapper;

    public AreaService(AreaMapper areaMapper, ZoneMapper zoneMapper,
                       BoundaryVersionMapper versionMapper, OrgMapper orgMapper) {
        this.areaMapper = areaMapper;
        this.zoneMapper = zoneMapper;
        this.versionMapper = versionMapper;
        this.orgMapper = orgMapper;
    }

    /**
     * 列表查询参数与数据范围。
     * 管理员不限；有单位的用户限本单位；没有单位的用户查不到任何作业区。
     */
    public Map<String, Object> scope(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.params(request);
        if (me.isAdmin()) {
            p.put("visibleAll", true);
        } else if (me.getOrgId() != null) {
            p.put("visibleOrg", me.getOrgId());
        } else {
            p.put("hidden", true);
        }
        return p;
    }

    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Map<String, Object> p = scope(request);
        return PageResult.of(p, () -> areaMapper.count(p), page -> areaMapper.page(p));
    }

    /** 地图总览：全部可见作业区的边界与中心 */
    public List<Map<String, Object>> map(HttpServletRequest request) {
        return areaMapper.selectForMap(scope(request));
    }

    /** 任务创建时选择作业区：只列启用中的 */
    public List<Map<String, Object>> options(HttpServletRequest request) {
        Map<String, Object> p = scope(request);
        p.put("status", "ACTIVE");
        return areaMapper.selectOptions(p);
    }

    /**
     * 作业区详情。授权用户得到完整边界、分区、边界版本历史、任务数；
     * 其他用户（含游客）只得到行政区与模糊化中心，不返回 boundary。
     */
    public Map<String, Object> detail(Long id) {
        WorkArea area = find(id);
        LoginUser me = Current.get();
        boolean authorized = isAuthorized(me, area);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", area.getId());
        out.put("name", area.getName());
        out.put("region", area.getRegion());
        out.put("status", area.getStatus());
        out.put("fuzzed", !authorized);
        out.put("can_manage", authorized && canManage(me, area));
        if (!authorized) {
            // 未授权用户只能查看启用中的作业区，位置只给到约 1 公里量级
            if (!"ACTIVE".equals(area.getStatus())) {
                throw BizException.notFound("作业区不存在");
            }
            out.put("habitat", area.getHabitat());
            out.put("key_species", area.getKeySpecies());
            out.put("center_lng", fuzzy(area.getCenterLng()));
            out.put("center_lat", fuzzy(area.getCenterLat()));
            return out;
        }
        out.put("area_no", area.getAreaNo());
        out.put("org_id", area.getOrgId());
        out.put("habitat", area.getHabitat());
        out.put("key_species", area.getKeySpecies());
        out.put("center_lng", area.getCenterLng());
        out.put("center_lat", area.getCenterLat());
        out.put("boundary_type", area.getBoundaryType());
        out.put("boundary", area.getBoundary());
        out.put("boundary_version", area.getBoundaryVersion());
        out.put("manager_id", area.getManagerId());
        Map<String, Object> names = areaMapper.selectNames(id);
        out.put("org_name", names == null ? null : names.get("org_name"));
        out.put("manager_name", names == null ? null : names.get("manager_name"));
        out.put("description", area.getDescription());
        out.put("created_at", area.getCreatedAt());
        out.put("updated_at", area.getUpdatedAt());
        Map<String, Object> usage = areaMapper.usage(id);
        out.put("task_count", usage.get("task_count"));
        List<Map<String, Object>> zones = zoneMapper.listByArea(id);
        out.put("zone_count", zones.stream().filter(z -> "ACTIVE".equals(String.valueOf(z.get("status")))).count());
        out.put("zones", zones);
        out.put("versions", versionMapper.listByRef(AREA_TYPE, id));
        return out;
    }

    @OpLog(value = "新增作业区", bizType = "WORK_AREA")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        Long orgId = resolveOrg(me, body.get("orgId"));
        String name = requiredName(body);
        WorkArea area = new WorkArea();
        area.setAreaNo(Nos.next("WA"));
        area.setOrgId(orgId);
        area.setName(name);
        area.setHabitat(AreaSupport.text(body, "habitat", 64, "生境"));
        area.setKeySpecies(AreaSupport.text(body, "keySpecies", 255, "重点动植物"));
        area.setRegion(AreaSupport.text(body, "region", 64, "行政区"));
        area.setDescription(AreaSupport.text(body, "description", 500, "说明"));
        String status = AreaSupport.status(body.get("status"), "DISABLED");
        area.setStatus(status == null ? "ACTIVE" : status);
        area.setManagerId(manager(orgId, body.get("managerId")));

        // 任务发布前必须存在有效边界：新建必须带边界，中心点缺省取边界中心
        String boundary = AreaSupport.str(body.get("boundary"));
        GeoUtil.Boundary parsed = AreaSupport.boundary(boundary, AreaSupport.str(body.get("boundaryType")));
        Double lng = AreaSupport.dbl(body.get("centerLng"), "中心点经度");
        Double lat = AreaSupport.dbl(body.get("centerLat"), "中心点纬度");
        if ((lng == null) != (lat == null)) {
            throw BizException.badRequest("中心点须同时填写经度和纬度");
        }
        if (lng == null) {
            double[] center = parsed.center();
            lng = round6(center[0]);
            lat = round6(center[1]);
        }
        GeoUtil.checkCoord(lng, lat);
        area.setCenterLng(lng);
        area.setCenterLat(lat);
        area.setBoundaryType(parsed.type);
        area.setBoundary(boundary);
        area.setBoundaryVersion(1);
        areaMapper.insert(area);
        addVersion(AREA_TYPE, area.getId(), 1, boundary, me.getId(), "初始边界");
        return area.getId();
    }

    /**
     * 修改基本信息、状态、中心点与边界。
     * 边界发生变化时版本号加 1 并写入版本历史；只改文字信息不产生新版本。
     * 新边界必须继续包含全部分区；已发布任务的计划快照不受影响。
     */
    @OpLog(value = "修改作业区", bizType = "WORK_AREA")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, Map<String, Object> body) {
        WorkArea area = find(id);
        LoginUser me = requireManage(area);
        if (body.containsKey("name")) {
            area.setName(requiredName(body));
        }
        if (body.containsKey("habitat")) {
            area.setHabitat(AreaSupport.text(body, "habitat", 64, "生境"));
        }
        if (body.containsKey("keySpecies")) {
            area.setKeySpecies(AreaSupport.text(body, "keySpecies", 255, "重点动植物"));
        }
        if (body.containsKey("region")) {
            area.setRegion(AreaSupport.text(body, "region", 64, "行政区"));
        }
        if (body.containsKey("description")) {
            area.setDescription(AreaSupport.text(body, "description", 500, "说明"));
        }
        String status = AreaSupport.status(body.get("status"), "DISABLED");
        if (status != null) {
            area.setStatus(status);
        }
        if (body.containsKey("managerId")) {
            area.setManagerId(manager(area.getOrgId(), body.get("managerId")));
        }
        // 单位管理者不能把作业区划到别的单位
        if (body.containsKey("orgId") && me.isAdmin()) {
            Long orgId = AreaSupport.requireNum(body.get("orgId"), "所属单位");
            if (!orgId.equals(area.getOrgId())) {
                area.setOrgId(orgId);
                area.setManagerId(manager(orgId, area.getManagerId()));
            }
        }

        int newVersion = area.getBoundaryVersion();
        String remark = null;
        if (body.containsKey("boundary")) {
            String boundary = AreaSupport.str(body.get("boundary"));
            GeoUtil.Boundary parsed = AreaSupport.boundary(boundary, AreaSupport.str(body.get("boundaryType")));
            requireZonesInside(area.getId(), parsed);
            if (!sameBoundary(area, boundary, parsed.type)) {
                newVersion += 1;
                remark = AreaSupport.text(body, "remark", 255, "变更说明");
            }
            area.setBoundaryType(parsed.type);
            area.setBoundary(boundary);
        }
        if (body.containsKey("centerLng") || body.containsKey("centerLat")) {
            Double lng = AreaSupport.dbl(body.get("centerLng"), "中心点经度");
            Double lat = AreaSupport.dbl(body.get("centerLat"), "中心点纬度");
            if (lng == null || lat == null) {
                throw BizException.badRequest("中心点须同时填写经度和纬度");
            }
            GeoUtil.checkCoord(lng, lat);
            area.setCenterLng(round6(lng));
            area.setCenterLat(round6(lat));
        }
        if (newVersion != area.getBoundaryVersion()) {
            area.setBoundaryVersion(newVersion);
            addVersion(AREA_TYPE, id, newVersion, area.getBoundary(), me.getId(),
                    remark == null ? "第 " + newVersion + " 版边界" : remark);
        }
        areaMapper.update(area);
        return detail(id);
    }

    /** 启用/停用：只改状态，历史任务的空间证据保持不变 */
    @OpLog(value = "启用或停用作业区", bizType = "WORK_AREA")
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, String status) {
        WorkArea area = find(id);
        requireManage(area);
        String value = AreaSupport.status(status, "DISABLED");
        if (value == null) {
            throw BizException.badRequest("状态只能是 ACTIVE 或 DISABLED");
        }
        areaMapper.updateStatus(id, value);
    }

    /** 逻辑删除；有执行记录（任务、观察记录、样本）时拒绝并说明原因 */
    @OpLog(value = "删除作业区", bizType = "WORK_AREA")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        WorkArea area = find(id);
        requireManage(area);
        Map<String, Object> usage = areaMapper.usage(id);
        List<String> reasons = new ArrayList<>();
        String taskCount = String.valueOf(usage.get("task_count"));
        if (!"0".equals(taskCount)) {
            reasons.add("调查任务 " + taskCount + " 个");
        }
        String obsCount = String.valueOf(usage.get("observation_count"));
        if (!"0".equals(obsCount)) {
            reasons.add("观察记录 " + obsCount + " 条");
        }
        String sampleCount = String.valueOf(usage.get("sample_count"));
        if (!"0".equals(sampleCount)) {
            reasons.add("物种样本 " + sampleCount + " 份");
        }
        if (!reasons.isEmpty()) {
            throw BizException.conflict("作业区已有" + String.join("、", reasons) + "，不能删除；如不再使用可将其停用，历史记录的空间证据会保留");
        }
        zoneMapper.logicDeleteByArea(id);
        areaMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除作业区", bizType = "WORK_AREA")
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

    /** 按历史版本还原边界：载入该版本边界后仍作为新版本保存，历史不被覆盖 */
    @OpLog(value = "还原作业区边界", bizType = "WORK_AREA")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restoreVersion(Long id, Integer version) {
        WorkArea area = find(id);
        requireManage(area);
        if (version == null || version < 1) {
            throw BizException.badRequest("请选择要还原的边界版本");
        }
        String boundary = versionMapper.boundaryOfVersion(AREA_TYPE, id, version);
        if (boundary == null) {
            throw BizException.notFound("边界版本不存在");
        }
        GeoUtil.Boundary parsed = AreaSupport.boundary(boundary, null);
        requireZonesInside(id, parsed);
        int newVersion = area.getBoundaryVersion() + 1;
        area.setBoundaryType(parsed.type);
        area.setBoundary(boundary);
        area.setBoundaryVersion(newVersion);
        double[] center = parsed.center();
        area.setCenterLng(round6(center[0]));
        area.setCenterLat(round6(center[1]));
        areaMapper.update(area);
        addVersion(AREA_TYPE, id, newVersion, boundary, Current.require().getId(), "由第 " + version + " 版还原");
        return detail(id);
    }

    // ------------------------------------------------------------------

    /** 版本历史（带修改人姓名） */
    List<Map<String, Object>> versions(String areaType, Long refId) {
        return versionMapper.listByRef(areaType, refId);
    }

    /** 写一条边界版本记录 */
    void addVersion(String areaType, Long refId, int version, String boundary, Long changedBy, String remark) {
        AreaBoundaryVersion record = new AreaBoundaryVersion();
        record.setAreaType(areaType);
        record.setAreaRefId(refId);
        record.setVersion(version);
        record.setBoundary(boundary);
        record.setChangedBy(changedBy);
        record.setRemark(remark);
        versionMapper.insert(record);
    }

    /** 新边界必须继续包含作业区下的全部分区，否则分区会脱离父作业区 */
    void requireZonesInside(Long areaId, GeoUtil.Boundary boundary) {
        for (Map<String, Object> zone : zoneMapper.listByArea(areaId)) {
            if (!"ACTIVE".equals(String.valueOf(zone.get("status")))) {
                continue;
            }
            GeoUtil.Boundary zoneBoundary;
            try {
                zoneBoundary = GeoUtil.parseBoundary(String.valueOf(zone.get("boundary")));
            } catch (BizException ex) {
                continue;
            }
            if (!GeoUtil.contains(boundary, zoneBoundary)) {
                throw BizException.badRequest("新边界未包含分区「" + zone.get("name") + "」，请先调整该分区");
            }
        }
    }

    /** 负责人可为空；指定时必须是本单位有效成员或系统管理员 */
    Long manager(Long orgId, Object value) {
        Long managerId = AreaSupport.num(value, "负责人");
        if (managerId == null) {
            return null;
        }
        if (orgMapper.countValidMember(orgId, managerId) == 0) {
            throw BizException.badRequest("负责人必须是该作业区所属单位的有效成员或系统管理员");
        }
        return managerId;
    }

    /** 系统管理员指定单位；单位管理者固定为本单位 */
    Long resolveOrg(LoginUser me, Object value) {
        if (!me.isAdmin() && !me.isOrgManager()) {
            throw BizException.forbidden("仅系统管理员或单位管理者可维护作业区");
        }
        Long orgId = me.isAdmin() ? AreaSupport.requireNum(value, "所属单位") : me.getOrgId();
        if (orgId == null) {
            throw BizException.badRequest("当前账号未设置所属单位，无法确定作业区所属单位");
        }
        return orgId;
    }

    boolean isAuthorized(LoginUser me, WorkArea area) {
        return me != null && (me.isAdmin()
                || (me.getOrgId() != null && me.getOrgId().equals(area.getOrgId())));
    }

    boolean canManage(LoginUser me, WorkArea area) {
        return me != null && (me.isAdmin()
                || (me.isOrgManager() && me.getOrgId() != null && me.getOrgId().equals(area.getOrgId())));
    }

    /** 读取作业区并校验可见范围：非授权用户不能借分区、版本等接口取得位置 */
    WorkArea requireVisible(Long id) {
        WorkArea area = find(id);
        if (!isAuthorized(Current.require(), area)) {
            throw BizException.forbidden(DENIED);
        }
        return area;
    }

    LoginUser requireManage(WorkArea area) {
        LoginUser me = Current.require();
        if (!canManage(me, area)) {
            throw BizException.forbidden(DENIED);
        }
        return me;
    }

    private WorkArea find(Long id) {
        WorkArea area = areaMapper.selectById(id);
        if (area == null) {
            throw BizException.notFound("作业区不存在");
        }
        return area;
    }

    private String requiredName(Map<String, Object> body) {
        String name = AreaSupport.text(body, "name", 64, "作业区名称");
        if (name == null) {
            throw BizException.badRequest("作业区名称不能为空");
        }
        return name;
    }

    /** 类型相同且坐标数值一致视为未改动（比较解析后的点，忽略 JSON 的空格与小数位写法） */
    private boolean sameBoundary(WorkArea area, String boundary, String type) {
        if (!type.equals(area.getBoundaryType())) {
            return false;
        }
        try {
            GeoUtil.Boundary old = GeoUtil.parseBoundary(area.getBoundary());
            GeoUtil.Boundary now = GeoUtil.parseBoundary(boundary);
            if (GeoUtil.CIRCLE.equals(type)) {
                return old.points.get(0)[0] == now.points.get(0)[0] && old.points.get(0)[1] == now.points.get(0)[1]
                        && old.radius == now.radius;
            }
            if (old.points.size() != now.points.size()) {
                return false;
            }
            for (int i = 0; i < old.points.size(); i++) {
                if (old.points.get(i)[0] != now.points.get(i)[0] || old.points.get(i)[1] != now.points.get(i)[1]) {
                    return false;
                }
            }
            return true;
        } catch (BizException ex) {
            return false;
        }
    }

    /** 模糊化中心：保留 2 位小数 */
    static BigDecimal fuzzy(Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    static double round6(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).doubleValue();
    }
}
