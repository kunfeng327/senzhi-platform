package com.senzhi.species.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.FileService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import com.senzhi.species.entity.Species;
import com.senzhi.species.entity.SpeciesSample;
import com.senzhi.species.entity.Taxon;
import com.senzhi.species.mapper.KnowledgeMapper;
import com.senzhi.species.mapper.SpeciesMapper;
import com.senzhi.species.mapper.SpeciesSampleMapper;
import com.senzhi.species.mapper.TaxonMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 物种图鉴、生物分类树、知识关系、样本与收藏。
 * 图鉴目录、介绍和样本统计共用同一物种编号（species_no）。
 */
@Service
public class SpeciesService {

    /** 分类等级顺序：界—门—纲—目—科—属—种 */
    public static final List<String> RANKS = List.of(
            "KINGDOM", "PHYLUM", "CLASS", "ORDER", "FAMILY", "GENUS", "SPECIES");

    private final TaxonMapper taxonMapper;
    private final SpeciesMapper speciesMapper;
    private final SpeciesSampleMapper sampleMapper;
    private final KnowledgeMapper knowledgeMapper;
    private final FileService fileService;

    public SpeciesService(TaxonMapper taxonMapper, SpeciesMapper speciesMapper,
                          SpeciesSampleMapper sampleMapper, KnowledgeMapper knowledgeMapper,
                          FileService fileService) {
        this.taxonMapper = taxonMapper;
        this.speciesMapper = speciesMapper;
        this.sampleMapper = sampleMapper;
        this.knowledgeMapper = knowledgeMapper;
        this.fileService = fileService;
    }

    // ------------------------------------------------------------------
    // 生物分类目录
    // ------------------------------------------------------------------

    /**
     * 分类树从数据库读取。按中文名、学名搜索时定位节点并返回需展开的祖先路径。
     */
    public Map<String, Object> tree(String kw) {
        List<Taxon> all = taxonMapper.selectAll();
        Map<Long, List<Long>> children = new HashMap<>();
        Map<Long, Taxon> byId = new LinkedHashMap<>();
        for (Taxon t : all) {
            byId.put(t.getId(), t);
            if (t.getParentId() != null) {
                children.computeIfAbsent(t.getParentId(), k -> new ArrayList<>()).add(t.getId());
            }
        }
        Map<Long, Long> direct = new HashMap<>();
        for (Map<String, Object> row : taxonMapper.countSpeciesByTaxon()) {
            direct.put(((Number) row.get("taxon_id")).longValue(), ((Number) row.get("cnt")).longValue());
        }
        Set<Long> expand = new HashSet<>();
        List<Map<String, Object>> matches = new ArrayList<>();
        String needle = kw == null ? "" : kw.trim().toLowerCase(Locale.ROOT);
        if (!needle.isEmpty()) {
            for (Taxon t : all) {
                boolean hit = t.getName().toLowerCase(Locale.ROOT).contains(needle)
                        || (t.getScientificName() != null
                        && t.getScientificName().toLowerCase(Locale.ROOT).contains(needle));
                if (hit) {
                    expand.addAll(ancestorIds(t, byId));
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("name", t.getName());
                    m.put("scientificName", t.getScientificName());
                    m.put("rank", t.getTaxonRank());
                    m.put("speciesId", t.getSpeciesId());
                    matches.add(m);
                }
            }
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Taxon t : all) {
            if (t.getParentId() == null) {
                roots.add(node(t, byId, children, direct, expand, 0));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tree", roots);
        out.put("matches", matches);
        out.put("expandIds", expand);
        out.put("ranks", RANKS);
        return out;
    }

    private Map<String, Object> node(Taxon t, Map<Long, Taxon> byId, Map<Long, List<Long>> children,
                                     Map<Long, Long> direct, Set<Long> expand, int depth) {
        // 深度超过分类等级数说明分类结构成环，直接截断
        if (depth > RANKS.size() + 1) {
            throw BizException.conflict("分类结构存在环，请检查父节点设置");
        }
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", t.getId());
        n.put("parentId", t.getParentId());
        n.put("name", t.getName());
        n.put("scientificName", t.getScientificName());
        n.put("rank", t.getTaxonRank());
        n.put("rankName", rankName(t.getTaxonRank()));
        n.put("source", t.getSource());
        n.put("speciesId", t.getSpeciesId());
        n.put("expand", expand.contains(t.getId()));
        long count = direct.getOrDefault(t.getId(), 0L);
        List<Map<String, Object>> kids = new ArrayList<>();
        for (Long cid : children.getOrDefault(t.getId(), List.of())) {
            Map<String, Object> child = node(byId.get(cid), byId, children, direct, expand, depth + 1);
            count += ((Number) child.get("count")).longValue();
            kids.add(child);
        }
        n.put("count", count);
        n.put("children", kids);
        return n;
    }

    private List<Long> ancestorIds(Taxon t, Map<Long, Taxon> byId) {
        List<Long> path = new ArrayList<>();
        Long pid = t.getParentId();
        while (pid != null) {
            path.add(pid);
            Taxon parent = byId.get(pid);
            pid = parent == null ? null : parent.getParentId();
        }
        return path;
    }

    public static String rankName(String rank) {
        return switch (rank) {
            case "KINGDOM" -> "界";
            case "PHYLUM" -> "门";
            case "CLASS" -> "纲";
            case "ORDER" -> "目";
            case "FAMILY" -> "科";
            case "GENUS" -> "属";
            case "SPECIES" -> "种";
            default -> rank;
        };
    }

    /** 从界到该节点的完整分类路径 */
    public List<Map<String, Object>> path(Long taxonId) {
        List<Map<String, Object>> path = new ArrayList<>();
        Taxon t = taxonMapper.selectById(taxonId);
        int guard = 0;
        while (t != null && guard++ <= RANKS.size() + 1) {
            Map<String, Object> n = new LinkedHashMap<>();
            n.put("id", t.getId());
            n.put("name", t.getName());
            n.put("scientificName", t.getScientificName());
            n.put("rank", t.getTaxonRank());
            n.put("rankName", rankName(t.getTaxonRank()));
            path.add(0, n);
            t = t.getParentId() == null ? null : taxonMapper.selectById(t.getParentId());
        }
        return path;
    }

    /** 节点及其全部后代，用于“点击上级节点展示全部下级物种” */
    public List<Long> subtreeIds(Long taxonId) {
        List<Long> ids = new ArrayList<>();
        List<Taxon> all = taxonMapper.selectAll();
        Map<Long, List<Long>> children = new HashMap<>();
        for (Taxon t : all) {
            if (t.getParentId() != null) {
                children.computeIfAbsent(t.getParentId(), k -> new ArrayList<>()).add(t.getId());
            }
        }
        collect(taxonId, children, ids, 0);
        return ids;
    }

    private void collect(Long id, Map<Long, List<Long>> children, List<Long> out, int depth) {
        if (depth > RANKS.size() + 1 || out.contains(id)) {
            return;
        }
        out.add(id);
        for (Long cid : children.getOrDefault(id, List.of())) {
            collect(cid, children, out, depth + 1);
        }
    }

    private Set<Long> descendantIds(Long id) {
        return new HashSet<>(subtreeIds(id));
    }

    public Taxon getTaxon(Long id) {
        Taxon t = taxonMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("分类节点不存在");
        }
        return t;
    }

    @OpLog(value = "新增分类节点", bizType = "TAXON")
    @Transactional
    public Long createTaxon(Map<String, Object> body) {
        Current.requireAdmin("仅管理员可维护分类目录");
        Taxon t = new Taxon();
        t.setParentId(Queries.longOf(str(body.get("parentId")), "父节点"));
        t.setName(Queries.require(str(body.get("name")), "分类名称"));
        t.setScientificName(Queries.optional(str(body.get("scientificName")), 128, "学名"));
        t.setTaxonRank(Queries.require(str(body.get("rank")), "分类等级"));
        t.setSource(Queries.optional(str(body.get("source")), 128, "分类来源"));
        t.setSort(body.get("sort") == null ? 0 : ((Number) body.get("sort")).intValue());
        t.setSpeciesId(Queries.longOf(str(body.get("speciesId")), "关联物种"));
        checkRank(t, null);
        taxonMapper.insert(t);
        if (t.getSpeciesId() != null) {
            linkSpecies(t.getSpeciesId(), t.getId());
        }
        return t.getId();
    }

    @OpLog(value = "修改分类节点", bizType = "TAXON")
    @Transactional
    public void updateTaxon(Long id, Map<String, Object> body) {
        Current.requireAdmin("仅管理员可维护分类目录");
        Taxon t = getTaxon(id);
        Long newParentId = body.get("parentId") == null ? t.getParentId()
                : Queries.longOf(str(body.get("parentId")), "父节点");
        // 分类结构不能形成环：父节点不能是自己或自己的后代
        if (id.equals(newParentId) || descendantIds(id).contains(newParentId)) {
            throw BizException.conflict("父节点不能是自身或其下级节点，分类结构不能成环");
        }
        t.setParentId(newParentId);
        t.setName(body.get("name") == null ? t.getName() : Queries.require(str(body.get("name")), "分类名称"));
        t.setScientificName(body.get("scientificName") == null ? t.getScientificName()
                : Queries.optional(str(body.get("scientificName")), 128, "学名"));
        t.setTaxonRank(body.get("rank") == null ? t.getTaxonRank() : Queries.require(str(body.get("rank")), "分类等级"));
        t.setSource(body.get("source") == null ? t.getSource() : Queries.optional(str(body.get("source")), 128, "分类来源"));
        if (body.get("sort") != null) {
            t.setSort(((Number) body.get("sort")).intValue());
        }
        if (body.get("speciesId") != null) {
            t.setSpeciesId(Queries.longOf(str(body.get("speciesId")), "关联物种"));
        }
        checkRank(t, id);
        taxonMapper.update(t);
        if (t.getSpeciesId() != null) {
            linkSpecies(t.getSpeciesId(), t.getId());
        }
    }

    /** 等级须比父节点低一级；种级节点必须关联真实物种 */
    private void checkRank(Taxon t, Long selfId) {
        int rank = RANKS.indexOf(t.getTaxonRank());
        if (rank < 0) {
            throw BizException.badRequest("分类等级无效");
        }
        if (rank == 0) {
            if (t.getParentId() != null) {
                throw BizException.badRequest("界为顶级节点，不能设置父节点");
            }
            return;
        }
        Taxon parent = t.getParentId() == null ? null : taxonMapper.selectById(t.getParentId());
        if (parent == null || parent.getId().equals(selfId)) {
            throw BizException.badRequest("父分类节点不存在");
        }
        if (RANKS.indexOf(parent.getTaxonRank()) != rank - 1) {
            throw BizException.badRequest("子节点等级须比父节点低一级");
        }
        if (rank == RANKS.size() - 1) {
            if (t.getSpeciesId() == null) {
                throw BizException.badRequest("种级节点必须关联真实物种");
            }
        } else if (t.getSpeciesId() != null) {
            throw BizException.badRequest("只有种级节点可以关联物种");
        }
    }

    private void linkSpecies(Long speciesId, Long taxonId) {
        Species s = speciesMapper.selectById(speciesId);
        if (s == null) {
            throw BizException.notFound("关联的物种不存在");
        }
        // 只更新物种的分类归属，其余字段保持不变
        Species full = speciesMapper.selectById(speciesId);
        full.setTaxonId(taxonId);
        speciesMapper.update(full);
    }

    /** 有子节点或关联物种的分类须先处理关联，不能删除 */
    public String deleteTaxonReason(Long id) {
        if (taxonMapper.countChildren(id) > 0) {
            return "存在下级分类节点，请先处理下级节点";
        }
        Taxon t = taxonMapper.selectById(id);
        if (t != null && t.getSpeciesId() != null && speciesMapper.selectById(t.getSpeciesId()) != null) {
            return "该节点关联物种 " + speciesMapper.selectById(t.getSpeciesId()).getName() + "，请先解除关联";
        }
        return null;
    }

    @OpLog(value = "删除分类节点", bizType = "TAXON")
    @Transactional
    public void deleteTaxon(Long id) {
        Current.requireAdmin("仅管理员可维护分类目录");
        String reason = deleteTaxonReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        if (taxonMapper.logicDelete(id) == 0) {
            throw BizException.notFound("分类节点不存在");
        }
    }

    @OpLog(value = "批量删除分类节点", bizType = "TAXON")
    public BatchResult batchDeleteTaxa(List<Long> ids) {
        Current.requireAdmin("仅管理员可维护分类目录");
        return BatchResult.run(ids, id -> {
            try {
                deleteTaxon(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    // ------------------------------------------------------------------
    // 物种档案
    // ------------------------------------------------------------------

    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        if (p.get("taxonId") != null) {
            p.put("taxonIds", subtreeIds(Queries.longOf(str(p.get("taxonId")), "分类节点")));
        }
        LoginUser me = Current.get();
        // 非管理员只能查询已发布的物种；未发布资料在后台维护
        if (me == null || !me.isAdmin()) {
            p.put("status", "PUBLISHED");
        }
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> speciesMapper.count(p), page -> speciesMapper.page(p));
        markFavorite(result.getList(), me);
        return result;
    }

    private void markFavorite(List<Map<String, Object>> rows, LoginUser me) {
        fileService.decorate(rows, "image_stored", "image_url");
        if (me == null || rows.isEmpty()) {
            return;
        }
        List<Long> ids = rows.stream().map(r -> ((Number) r.get("id")).longValue()).toList();
        Set<Long> fav = new HashSet<>(speciesMapper.favoriteIds(me.getId(), ids));
        for (Map<String, Object> row : rows) {
            row.put("favorited", fav.contains(((Number) row.get("id")).longValue()));
        }
    }

    public Map<String, Object> detail(Long id) {
        Species s = speciesMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("物种不存在");
        }
        LoginUser me = Current.get();
        if (!"PUBLISHED".equals(s.getStatus()) && (me == null || !me.isAdmin())) {
            throw BizException.notFound("物种不存在");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", s.getId());
        out.put("speciesNo", s.getSpeciesNo());
        out.put("category", s.getCategory());
        out.put("name", s.getName());
        out.put("scientificName", s.getScientificName());
        out.put("habitat", s.getHabitat());
        out.put("features", s.getFeatures());
        out.put("description", s.getDescription());
        out.put("protectionLevel", s.getProtectionLevel());
        out.put("protectionSource", s.getProtectionSource());
        out.put("source", s.getSource());
        out.put("status", s.getStatus());
        out.put("createdAt", s.getCreatedAt());
        out.put("taxonId", s.getTaxonId());
        out.put("taxonPath", s.getTaxonId() == null ? List.of() : path(s.getTaxonId()));
        out.put("imageUrl", null);
        if (s.getImageAttachmentId() != null) {
            var att = fileService.find(s.getImageAttachmentId());
            if (att != null) {
                out.put("imageUrl", att.getUrl());
            }
        }
        out.put("sampleStats", sampleStats(List.of(id)).getOrDefault(id, Map.of("image", 0, "audio", 0, "pending", 0)));
        out.put("favorited", me != null && !speciesMapper.favoriteIds(me.getId(), List.of(id)).isEmpty());
        out.put("relations", knowledgeMapper.relationsOfSpecies(id));
        List<Map<String, Object>> observations = knowledgeMapper.publicObservations(id, 10);
        out.put("observations", observations);
        out.put("observationCount", knowledgeMapper.countPublicObservations(id));
        out.put("canEdit", me != null && me.isAdmin());
        out.put("canPropose", me != null && me.isExpert());
        return out;
    }

    /** 按物种与介质统计样本数，无样本的物种补 0 */
    public Map<Long, Map<String, Object>> sampleStats(List<Long> speciesIds) {
        Map<Long, Map<String, Object>> stats = new HashMap<>();
        for (Map<String, Object> row : speciesMapper.sampleStats(speciesIds)) {
            Long sid = ((Number) row.get("species_id")).longValue();
            Map<String, Object> item = stats.computeIfAbsent(sid, k -> new HashMap<>(Map.of(
                    "image", 0L, "audio", 0L, "pending", 0L)));
            item.put(String.valueOf(row.get("media_type")).toLowerCase(Locale.ROOT),
                    ((Number) row.get("cnt")).longValue());
        }
        return stats;
    }

    @OpLog(value = "新增物种", bizType = "SPECIES")
    @Transactional
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.requireAdmin("仅管理员可维护物种资料");
        Species s = new Species();
        fill(s, body, true);
        s.setSpeciesNo(Nos.next("SP"));
        s.setMaintainerId(me.getId());
        speciesMapper.insert(s);
        return s.getId();
    }

    @OpLog(value = "修改物种", bizType = "SPECIES")
    @Transactional
    public void update(Long id, Map<String, Object> body) {
        Current.requireAdmin("仅管理员可维护物种资料");
        Species s = speciesMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("物种不存在");
        }
        fill(s, body, false);
        speciesMapper.update(s);
    }

    /** 保护等级只有在填写来源时才允许录入，不确定字段不得自行编造 */
    private void fill(Species s, Map<String, Object> body, boolean creating) {
        if (creating || body.get("name") != null) {
            s.setName(Queries.require(str(body.get("name")), "中文名"));
        }
        if (creating || body.get("scientificName") != null) {
            s.setScientificName(Queries.require(str(body.get("scientificName")), "学名"));
        }
        if (creating) {
            s.setCategory(Queries.require(str(body.get("category")), "类别"));
        } else if (body.get("category") != null) {
            s.setCategory(str(body.get("category")));
        }
        if (!"ANIMAL".equals(s.getCategory()) && !"PLANT".equals(s.getCategory())) {
            throw BizException.badRequest("类别只能是动物或植物");
        }
        if (body.get("taxonId") != null) {
            s.setTaxonId(Queries.longOf(str(body.get("taxonId")), "分类节点"));
        }
        if (s.getTaxonId() == null) {
            throw BizException.badRequest("请选择所属分类节点");
        }
        Taxon taxon = taxonMapper.selectById(s.getTaxonId());
        if (taxon == null) {
            throw BizException.badRequest("所属分类节点不存在");
        }
        s.setHabitat(Queries.optional(str(body.get("habitat")), 255, "生境"));
        s.setFeatures(Queries.optional(str(body.get("features")), 5000, "形态特征"));
        s.setDescription(Queries.optional(str(body.get("description")), 5000, "简介"));
        s.setSource(Queries.optional(str(body.get("source")), 255, "资料来源"));
        String level = Queries.optional(str(body.get("protectionLevel")), 64, "保护等级");
        String levelSource = Queries.optional(str(body.get("protectionSource")), 255, "保护等级来源");
        if (level != null && !level.isBlank() && (levelSource == null || levelSource.isBlank())) {
            throw BizException.badRequest("录入保护等级必须填写明确来源");
        }
        s.setProtectionLevel(level);
        s.setProtectionSource(levelSource);
        if (body.get("imageAttachmentId") != null) {
            s.setImageAttachmentId(Queries.longOf(str(body.get("imageAttachmentId")), "图片"));
        }
        if (body.get("status") != null) {
            s.setStatus(str(body.get("status")));
        }
        if (creating) {
            s.setStatus(body.get("status") == null ? "PUBLISHED" : str(body.get("status")));
        }
    }

    /** 物种采用逻辑删除，历史观察与样本保留；仍被分类树叶节点引用时拒绝 */
    public String deleteReason(Long id) {
        Species s = speciesMapper.selectById(id);
        if (s == null) {
            return "物种不存在";
        }
        if (speciesMapper.countReferences(id) > 0) {
            return "物种存在关联的分类、样本、观察或问答记录，建议停用而不是删除";
        }
        return null;
    }

    @OpLog(value = "删除物种", bizType = "SPECIES")
    @Transactional
    public void delete(Long id) {
        Current.requireAdmin("仅管理员可维护物种资料");
        String reason = deleteReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        speciesMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除物种", bizType = "SPECIES")
    public BatchResult batchDelete(List<Long> ids) {
        Current.requireAdmin("仅管理员可维护物种资料");
        return BatchResult.run(ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    public List<Map<String, Object>> recommended(String category, int limit) {
        List<Map<String, Object>> rows = speciesMapper.recommended(category, Math.max(1, Math.min(limit, 20)));
        fileService.decorate(rows, "image_stored", "image_url");
        return rows;
    }

    public List<Map<String, Object>> options(String kw) {
        Map<String, Object> p = new HashMap<>();
        p.put("kw", kw == null || kw.isBlank() ? null : kw);
        p.put("status", "PUBLISHED");
        p.put("pageNum", 1);
        p.put("pageSize", 30);
        p.put("offset", 0);
        p.put("limit", 30);
        p.put("category", null);
        p.put("habitat", null);
        p.put("taxonomy", null);
        p.put("taxonIds", null);
        List<Map<String, Object>> rows = speciesMapper.page(p);
        fileService.decorate(rows, "image_stored", "image_url");
        return rows;
    }

    // ------------------------------------------------------------------
    // 收藏
    // ------------------------------------------------------------------

    @OpLog(value = "收藏物种", bizType = "FAVORITE")
    public void favorite(Long speciesId) {
        LoginUser me = Current.require();
        if (speciesMapper.selectById(speciesId) == null) {
            throw BizException.notFound("物种不存在");
        }
        knowledgeMapper.insertFavorite(me.getId(), speciesId);
    }

    @OpLog(value = "取消收藏", bizType = "FAVORITE")
    public void unfavorite(Long speciesId) {
        knowledgeMapper.deleteFavorite(Current.require().getId(), speciesId);
    }

    public PageResult<Map<String, Object>> favorites(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.params(request);
        PageResult<Map<String, Object>> result = PageResult.of(p,
                () -> speciesMapper.countFavorites(p, me.getId()),
                page -> speciesMapper.favoritesOf(p, me.getId()));
        result.getList().forEach(r -> r.put("favorited", true));
        fileService.decorate(result.getList(), "image_stored", "image_url");
        return result;
    }

    /** 收藏列表的批量删除只影响本人的收藏 */
    @OpLog(value = "批量取消收藏", bizType = "FAVORITE")
    public BatchResult batchUnfavorite(List<Long> speciesIds) {
        LoginUser me = Current.require();
        knowledgeMapper.deleteFavorites(me.getId(), speciesIds);
        return BatchResult.run(speciesIds, id -> null);
    }

    // ------------------------------------------------------------------
    // 物种资料修改建议
    // ------------------------------------------------------------------

    /** 专家提交条目修改建议，审核通过后才更新公开资料 */
    public void proposeChange(Long speciesId, Map<String, Object> body) {
        LoginUser me = Current.require();
        if (!me.isExpert() && !me.isAdmin()) {
            throw BizException.forbidden("仅专家可提交物种资料修改建议");
        }
        Species s = speciesMapper.selectById(speciesId);
        if (s == null) {
            throw BizException.notFound("物种不存在");
        }
        String field = Queries.require(str(body.get("fieldName")), "修改字段");
        String oldValue = fieldValue(s, field);
        Map<String, Object> c = new HashMap<>();
        c.put("speciesId", speciesId);
        c.put("proposerId", me.getId());
        c.put("fieldName", field);
        c.put("oldValue", oldValue);
        c.put("newValue", Queries.require(str(body.get("newValue")), "修改后内容"));
        c.put("reason", Queries.optional(str(body.get("reason")), 500, "修改理由"));
        knowledgeMapper.insertChange(c);
    }

    private String fieldValue(Species s, String field) {
        return switch (field) {
            case "habitat" -> s.getHabitat();
            case "features" -> s.getFeatures();
            case "description" -> s.getDescription();
            case "protection_level" -> s.getProtectionLevel();
            case "source" -> s.getSource();
            default -> throw BizException.badRequest("不支持修改的字段：" + field);
        };
    }

    public PageResult<Map<String, Object>> changes(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        LoginUser me = Current.require();
        if (!me.isAdmin()) {
            p.put("proposerId", me.getId());
        }
        return PageResult.of(p, () -> knowledgeMapper.countChanges(p),
                page -> knowledgeMapper.pageChanges(p));
    }

    @OpLog(value = "审核物种修改建议", bizType = "SPECIES")
    @Transactional
    public void reviewChange(Long changeId, String conclusion, String opinion) {
        LoginUser me = Current.requireAdmin("仅管理员可审核物种资料修改");
        Map<String, Object> c = knowledgeMapper.selectChange(changeId);
        if (c == null) {
            throw BizException.notFound("修改建议不存在");
        }
        String status = "APPROVE".equals(conclusion) ? "APPROVED"
                : "REJECT".equals(conclusion) ? "REJECTED" : null;
        if (status == null) {
            throw BizException.badRequest("审核结论无效");
        }
        if (knowledgeMapper.updateChangeStatus(changeId, status, opinion, me.getId()) == 0) {
            throw BizException.conflict("该建议已处理");
        }
        if ("APPROVED".equals(status)) {
            Species s = speciesMapper.selectById(((Number) c.get("species_id")).longValue());
            if (s != null) {
                String field = String.valueOf(c.get("field_name"));
                switch (field) {
                    case "habitat" -> s.setHabitat(String.valueOf(c.get("new_value")));
                    case "features" -> s.setFeatures(String.valueOf(c.get("new_value")));
                    case "description" -> s.setDescription(String.valueOf(c.get("new_value")));
                    case "protection_level" -> s.setProtectionLevel(String.valueOf(c.get("new_value")));
                    case "source" -> s.setSource(String.valueOf(c.get("new_value")));
                    default -> throw BizException.badRequest("不支持修改的字段：" + field);
                }
                s.setMaintainerId(me.getId());
                speciesMapper.update(s);
            }
        }
    }

    // ------------------------------------------------------------------
    // 物种样本
    // ------------------------------------------------------------------

    public PageResult<Map<String, Object>> samples(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        // 图鉴样本为公开知识，不包含精确位置；精确位置随观察记录受权限控制
        p.put("scope", Scope.all());
        return samplePage(p);
    }

    public PageResult<Map<String, Object>> mySamples(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.scoped(request, me, "ss.creator_id", "ss.org_id");
        return samplePage(p);
    }

    private PageResult<Map<String, Object>> samplePage(Map<String, Object> p) {
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> sampleMapper.count(p), page -> sampleMapper.page(p));
        fileService.decorate(result.getList(), "stored_name", "url");
        return result;
    }

    /** 由识别或现场观察保存样本时调用：一份媒体对应一条样本，不重复计数 */
    @Transactional
    public SpeciesSample createSample(Long attachmentId, Long speciesId, String mediaType,
                                      Long observationId, Long workAreaId, Long orgId,
                                      Long creatorId, String source, String description) {
        if (attachmentId == null) {
            return null;
        }
        SpeciesSample exists = sampleMapper.selectByAttachment(attachmentId);
        if (exists != null) {
            return exists;
        }
        if (speciesId != null && speciesMapper.selectById(speciesId) == null) {
            throw BizException.notFound("物种不存在");
        }
        SpeciesSample s = new SpeciesSample();
        s.setSampleNo(Nos.next("SMP"));
        s.setAttachmentId(attachmentId);
        s.setSpeciesId(speciesId);
        s.setMediaType(mediaType);
        s.setObservationId(observationId);
        s.setWorkAreaId(workAreaId);
        s.setOrgId(orgId);
        s.setCreatorId(creatorId);
        s.setCollectedAt(new Date());
        s.setSource(source);
        s.setReviewStatus("PUBLISHED");
        s.setDescription(description);
        sampleMapper.insert(s);
        return s;
    }

    /** 授权人员手工录入样本；未确定物种可暂不关联（待鉴定） */
    @OpLog(value = "录入样本", bizType = "SAMPLE")
    @Transactional
    public Long addSample(Map<String, Object> body) {
        LoginUser me = Current.require();
        Long attachmentId = Queries.longOf(str(body.get("attachmentId")), "文件");
        Long speciesId = Queries.longOf(str(body.get("speciesId")), "物种");
        String mediaType = fileService.get(attachmentId).getMediaType();
        if (!"IMAGE".equals(mediaType) && !"AUDIO".equals(mediaType)) {
            throw BizException.badRequest("样本只支持图像或音频");
        }
        return createSample(attachmentId, speciesId, mediaType, null, null, me.getOrgId(),
                me.getId(), "MANUAL", Queries.optional(str(body.get("description")), 500, "说明"))
                .getId();
    }

    @OpLog(value = "修改样本关联", bizType = "SAMPLE")
    @Transactional
    public void updateSample(Long id, Map<String, Object> body) {
        SpeciesSample s = sampleMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("样本不存在");
        }
        checkSampleOwner(s);
        if (body.get("speciesId") != null || body.containsKey("speciesId")) {
            Long speciesId = Queries.longOf(str(body.get("speciesId")), "物种");
            if (speciesId != null && speciesMapper.selectById(speciesId) == null) {
                throw BizException.notFound("物种不存在");
            }
            s.setSpeciesId(speciesId);
        }
        if (body.get("description") != null) {
            s.setDescription(Queries.optional(str(body.get("description")), 500, "说明"));
        }
        sampleMapper.update(s);
    }

    private void checkSampleOwner(SpeciesSample s) {
        LoginUser me = Current.require();
        if (!me.isAdmin() && !me.getId().equals(s.getCreatorId())) {
            throw BizException.forbidden("只能修改本人录入的样本");
        }
    }

    @OpLog(value = "删除样本", bizType = "SAMPLE")
    @Transactional
    public void deleteSample(Long id) {
        SpeciesSample s = sampleMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("样本不存在");
        }
        checkSampleOwner(s);
        sampleMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除样本", bizType = "SAMPLE")
    public BatchResult batchDeleteSamples(List<Long> ids) {
        return BatchResult.run(ids, id -> {
            try {
                deleteSample(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    // ------------------------------------------------------------------
    // 知识实体、知识关系与关系图
    // ------------------------------------------------------------------

    public PageResult<Map<String, Object>> entities(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        return PageResult.of(p, () -> knowledgeMapper.countEntities(p),
                page -> knowledgeMapper.pageEntities(p));
    }

    @OpLog(value = "保存知识实体", bizType = "ENTITY")
    @Transactional
    public Long saveEntity(Long id, Map<String, Object> body) {
        Current.requireAdmin("仅管理员可维护知识实体");
        Map<String, Object> e = new HashMap<>();
        e.put("id", id);
        e.put("entityType", Queries.require(str(body.get("entityType")), "实体类型"));
        e.put("name", Queries.require(str(body.get("name")), "名称"));
        e.put("summary", Queries.optional(str(body.get("summary")), 500, "简介"));
        e.put("source", Queries.optional(str(body.get("source")), 255, "来源"));
        if (id == null) {
            knowledgeMapper.insertEntity(e);
            return ((Number) e.get("id")).longValue();
        }
        knowledgeMapper.updateEntity(e);
        return id;
    }

    public String deleteEntityReason(Long id) {
        if (knowledgeMapper.selectEntity(id) == null) {
            return "知识实体不存在";
        }
        return knowledgeMapper.countEntityRelations(id) > 0 ? "实体存在知识关系，请先删除关联关系" : null;
    }

    @OpLog(value = "删除知识实体", bizType = "ENTITY")
    @Transactional
    public void deleteEntity(Long id) {
        Current.requireAdmin("仅管理员可维护知识实体");
        String reason = deleteEntityReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        knowledgeMapper.logicDeleteEntity(id);
    }

    @OpLog(value = "批量删除知识实体", bizType = "ENTITY")
    public BatchResult batchDeleteEntities(List<Long> ids) {
        Current.requireAdmin("仅管理员可维护知识实体");
        return BatchResult.run(ids, id -> {
            try {
                deleteEntity(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    public PageResult<Map<String, Object>> relations(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        return PageResult.of(p, () -> knowledgeMapper.countRelations(p),
                page -> knowledgeMapper.pageRelations(p));
    }

    /** 主体与客体须指向真实存在的物种或知识实体 */
    @OpLog(value = "保存知识关系", bizType = "RELATION")
    @Transactional
    public Long saveRelation(Long id, Map<String, Object> body) {
        Current.requireAdmin("仅管理员可维护知识关系");
        Map<String, Object> r = new HashMap<>();
        r.put("id", id);
        r.put("subjectType", Queries.require(str(body.get("subjectType")), "主体类型"));
        r.put("subjectId", Queries.longOf(str(body.get("subjectId")), "主体"));
        r.put("relationType", Queries.require(str(body.get("relationType")), "关系类型"));
        r.put("objectType", Queries.require(str(body.get("objectType")), "客体类型"));
        r.put("objectId", Queries.longOf(str(body.get("objectId")), "客体"));
        r.put("source", Queries.optional(str(body.get("source")), 255, "来源"));
        r.put("status", "PUBLISHED");
        checkTarget(r.get("subjectType"), ((Number) r.get("subjectId")).longValue());
        checkTarget(r.get("objectType"), ((Number) r.get("objectId")).longValue());
        if (id == null) {
            knowledgeMapper.insertRelation(r);
            return ((Number) r.get("id")).longValue();
        }
        knowledgeMapper.updateRelation(r);
        return id;
    }

    private void checkTarget(Object type, Long id) {
        boolean ok = "SPECIES".equals(type) ? speciesMapper.selectById(id) != null
                : "ENTITY".equals(type) && knowledgeMapper.selectEntity(id) != null;
        if (!ok) {
            throw BizException.badRequest("关系主体或客体必须是真实存在的物种或知识条目");
        }
    }

    @OpLog(value = "删除知识关系", bizType = "RELATION")
    @Transactional
    public void deleteRelation(Long id) {
        Current.requireAdmin("仅管理员可维护知识关系");
        if (knowledgeMapper.logicDeleteRelation(id) == 0) {
            throw BizException.notFound("知识关系不存在");
        }
    }

    @OpLog(value = "批量删除知识关系", bizType = "RELATION")
    public BatchResult batchDeleteRelations(List<Long> ids) {
        Current.requireAdmin("仅管理员可维护知识关系");
        return BatchResult.run(ids, id -> {
            try {
                deleteRelation(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    /**
     * 物种关系图：节点和关系均来自数据库。
     * 分类路径、生境、食物、相关物种、观察记录分别作为节点，点击可跳转。
     */
    public Map<String, Object> graph(Long speciesId) {
        Species s = speciesMapper.selectById(speciesId);
        if (s == null) {
            throw BizException.notFound("物种不存在");
        }
        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> edges = new ArrayList<>();
        String center = "species-" + s.getId();
        nodes.add(node(center, "SPECIES", s.getName(), s.getScientificName(), "/pages/species/detail?id=" + s.getId()));

        // 分类路径
        String prev = center;
        List<Map<String, Object>> path = s.getTaxonId() == null ? List.of() : path(s.getTaxonId());
        for (int i = path.size() - 1; i >= 0; i--) {
            Map<String, Object> t = path.get(i);
            String key = "taxon-" + t.get("id");
            nodes.add(node(key, "TAXON", String.valueOf(t.get("name")),
                    t.get("rankName") + " · " + t.get("scientificName"),
                    "/pages/species/index?taxonId=" + t.get("id")));
            edges.add(edge(prev, key, "属于"));
            prev = key;
        }

        // 知识关系
        for (Map<String, Object> r : knowledgeMapper.relationsOfSpecies(speciesId)) {
            boolean subjectIsSpecies = "SPECIES".equals(r.get("subject_type"))
                    && speciesId.equals(((Number) r.get("subject_id")).longValue());
            String otherType = subjectIsSpecies ? String.valueOf(r.get("object_type"))
                    : String.valueOf(r.get("subject_type"));
            Long otherId = ((Number) r.get(subjectIsSpecies ? "object_id" : "subject_id")).longValue();
            String name = String.valueOf(r.get(subjectIsSpecies ? "object_name" : "subject_name"));
            String key = otherType.toLowerCase(Locale.ROOT) + "-" + otherId;
            if (nodes.stream().noneMatch(n -> key.equals(n.get("id")))) {
                String sub = switch (otherType) {
                    case "SPECIES" -> String.valueOf(r.get(subjectIsSpecies ? "object_species_no" : "subject_species_no"));
                    case "ENTITY" -> entityTypeName(String.valueOf(r.get(subjectIsSpecies ? "object_entity_type" : "subject_entity_type")));
                    default -> "";
                };
                String link = "SPECIES".equals(otherType) ? "/pages/species/detail?id=" + otherId : null;
                nodes.add(node(key, otherType, name, sub, link));
            }
            edges.add(edge(subjectIsSpecies ? center : key, subjectIsSpecies ? key : center,
                    relationName(String.valueOf(r.get("relation_type")))));
        }

        // 样本与公开观察记录
        Map<String, Object> stats = sampleStats(List.of(speciesId)).getOrDefault(speciesId,
                Map.of("image", 0, "audio", 0));
        nodes.add(node("sample-image", "SAMPLE", "图像样本 " + stats.get("image") + " 份", "样本",
                "/pages/species/samples?speciesId=" + speciesId + "&mediaType=IMAGE"));
        nodes.add(node("sample-audio", "SAMPLE", "音频样本 " + stats.get("audio") + " 份", "样本",
                "/pages/species/samples?speciesId=" + speciesId + "&mediaType=AUDIO"));
        edges.add(edge(center, "sample-image", "有样本"));
        edges.add(edge(center, "sample-audio", "有样本"));
        long obsCount = knowledgeMapper.countPublicObservations(speciesId);
        nodes.add(node("observation", "OBSERVATION", "公开观察记录 " + obsCount + " 条", "经审核公开",
                "/pages/community/observations?speciesId=" + speciesId));
        edges.add(edge(center, "observation", "被观察到"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("center", s.getId());
        out.put("nodes", nodes);
        out.put("edges", edges);
        return out;
    }

    private static Map<String, Object> node(String id, String type, String name, Object sub, String link) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", id);
        n.put("type", type);
        n.put("name", name);
        n.put("sub", sub);
        n.put("link", link);
        return n;
    }

    private static Map<String, Object> edge(String source, String target, String label) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("source", source);
        e.put("target", target);
        e.put("label", label);
        return e;
    }

    public static String relationName(String type) {
        return switch (type) {
            case "HABITAT" -> "栖息于";
            case "FOOD" -> "取食";
            case "PREDATES" -> "捕食";
            case "RELATED" -> "相关";
            case "BELONGS_TO" -> "属于";
            default -> type;
        };
    }

    public static String entityTypeName(String type) {
        return switch (type) {
            case "HABITAT" -> "生境";
            case "FOOD" -> "食物";
            case "BEHAVIOR" -> "行为";
            case "THREAT" -> "威胁因素";
            case "GUIDE" -> "观察指南";
            default -> "知识条目";
        };
    }

    public static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
