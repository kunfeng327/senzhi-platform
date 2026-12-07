package com.senzhi.area.service;

import com.senzhi.area.entity.AreaZone;
import com.senzhi.area.entity.WorkArea;
import com.senzhi.area.mapper.ZoneMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.GeoUtil;
import com.senzhi.common.util.Nos;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 作业分区。
 * 规则：
 *   - 分区必须完全位于父作业区内，否则 400。
 *   - 与现有分区重叠时返回 409 并指明重叠的分区；管理者传 confirmOverlap=true 表示已知悉并继续。
 *   - 分区边界变更同样生成新版本（area_boundary_version.area_type = ZONE）。
 *   - 已有关联任务的分区不能删除。
 */
@Service
public class ZoneService {

    private final ZoneMapper zoneMapper;
    private final AreaService areaService;

    public ZoneService(ZoneMapper zoneMapper, AreaService areaService) {
        this.zoneMapper = zoneMapper;
        this.areaService = areaService;
    }

    /** 分区列表带负责人与任务数；非授权用户不能查看 */
    public List<Map<String, Object>> list(Long areaId) {
        areaService.requireVisible(areaId);
        return zoneMapper.listByArea(areaId);
    }

    /** 分区的边界版本历史，新的在前 */
    public List<Map<String, Object>> versions(Long id) {
        AreaZone zone = find(id);
        areaService.requireVisible(zone.getAreaId());
        return areaService.versions(AreaService.ZONE_TYPE, id);
    }

    @OpLog(value = "新增作业分区", bizType = "AREA_ZONE")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Long areaId, Map<String, Object> body) {
        WorkArea area = areaService.requireVisible(areaId);
        LoginUser me = areaService.requireManage(area);
        AreaZone zone = new AreaZone();
        zone.setZoneNo(Nos.next("ZN"));
        zone.setAreaId(areaId);
        zone.setName(requiredName(body));
        String status = AreaSupport.status(body.get("status"), "DISABLED");
        zone.setStatus(status == null ? "ACTIVE" : status);
        zone.setManagerId(areaService.manager(area.getOrgId(), body.get("managerId")));

        String boundary = AreaSupport.str(body.get("boundary"));
        GeoUtil.Boundary parsed = AreaSupport.boundary(boundary, AreaSupport.str(body.get("boundaryType")));
        requireInside(area, parsed);
        checkOverlap(areaId, null, parsed, body);

        zone.setBoundaryType(parsed.type);
        zone.setBoundary(boundary);
        zone.setBoundaryVersion(1);
        zoneMapper.insert(zone);
        areaService.addVersion(AreaService.ZONE_TYPE, zone.getId(), 1, boundary, me.getId(), "初始边界");
        return zone.getId();
    }

    /** 修改名称、负责人、状态与边界；边界变化生成新版本 */
    @OpLog(value = "修改作业分区", bizType = "AREA_ZONE")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        AreaZone zone = find(id);
        WorkArea area = areaService.requireVisible(zone.getAreaId());
        LoginUser me = areaService.requireManage(area);
        if (body.containsKey("name")) {
            zone.setName(requiredName(body));
        }
        String status = AreaSupport.status(body.get("status"), "DISABLED");
        if (status != null) {
            zone.setStatus(status);
        }
        if (body.containsKey("managerId")) {
            zone.setManagerId(areaService.manager(area.getOrgId(), body.get("managerId")));
        }
        if (body.containsKey("boundary")) {
            String boundary = AreaSupport.str(body.get("boundary"));
            GeoUtil.Boundary parsed = AreaSupport.boundary(boundary, AreaSupport.str(body.get("boundaryType")));
            requireInside(area, parsed);
            checkOverlap(zone.getAreaId(), zone.getId(), parsed, body);
            boolean changed = !parsed.type.equals(zone.getBoundaryType()) || !boundary.equals(zone.getBoundary());
            zone.setBoundaryType(parsed.type);
            zone.setBoundary(boundary);
            if (changed) {
                int version = zone.getBoundaryVersion() + 1;
                zone.setBoundaryVersion(version);
                String remark = AreaSupport.text(body, "remark", 255, "变更说明");
                areaService.addVersion(AreaService.ZONE_TYPE, id, version, boundary, me.getId(),
                        remark == null ? "第 " + version + " 版边界" : remark);
            }
        }
        zoneMapper.update(zone);
    }

    /** 逻辑删除；分区下已有调查任务时拒绝 */
    @OpLog(value = "删除作业分区", bizType = "AREA_ZONE")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        AreaZone zone = find(id);
        WorkArea area = areaService.requireVisible(zone.getAreaId());
        areaService.requireManage(area);
        long tasks = zoneMapper.countTasks(id);
        if (tasks > 0) {
            throw BizException.conflict("分区「" + zone.getName() + "」下已有 " + tasks + " 个调查任务，不能删除；可将其停用");
        }
        zoneMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除作业分区", bizType = "AREA_ZONE")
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

    /** 分区须完全位于父作业区内 */
    private void requireInside(WorkArea area, GeoUtil.Boundary zoneBoundary) {
        GeoUtil.Boundary parent = AreaSupport.boundary(area.getBoundary(), area.getBoundaryType());
        if (!GeoUtil.contains(parent, zoneBoundary)) {
            throw BizException.badRequest("分区必须完全位于作业区「" + area.getName() + "」范围内");
        }
    }

    /**
     * 与同作业区其他启用分区比较，最小距离为 0 视为重叠。
     * 未带 confirmOverlap 时抛 409，由管理者确认后带上该参数重试。
     */
    private void checkOverlap(Long areaId, Long selfId, GeoUtil.Boundary boundary, Map<String, Object> body) {
        for (Map<String, Object> other : zoneMapper.listByArea(areaId)) {
            Long otherId = Long.valueOf(String.valueOf(other.get("id")));
            if (otherId.equals(selfId) || !"ACTIVE".equals(String.valueOf(other.get("status")))) {
                continue;
            }
            GeoUtil.Boundary otherBoundary;
            try {
                otherBoundary = GeoUtil.parseBoundary(String.valueOf(other.get("boundary")));
            } catch (BizException ex) {
                continue;
            }
            if (GeoUtil.minDistance(boundary, otherBoundary) == 0) {
                if (!AreaSupport.flag(body.get("confirmOverlap"))) {
                    throw BizException.conflict("分区与现有分区 " + other.get("name") + " 重叠，请确认后继续");
                }
                return;
            }
        }
    }

    private AreaZone find(Long id) {
        AreaZone zone = zoneMapper.selectById(id);
        if (zone == null) {
            throw BizException.notFound("分区不存在");
        }
        return zone;
    }

    private String requiredName(Map<String, Object> body) {
        String name = AreaSupport.text(body, "name", 64, "分区名称");
        if (name == null) {
            throw BizException.badRequest("分区名称不能为空");
        }
        return name;
    }
}
