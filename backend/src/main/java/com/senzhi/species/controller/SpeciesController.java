package com.senzhi.species.controller;

import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.species.service.SpeciesService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/**
 * 物种图鉴与知识服务（/api/species）。浏览类接口游客可用，维护类接口须相应角色。
 */
@RestController
@RequestMapping("/api/species")
public class SpeciesController {

    private final SpeciesService speciesService;

    public SpeciesController(SpeciesService speciesService) {
        this.speciesService = speciesService;
    }

    // ---------------- 分类树 ----------------

    @GuestAllowed
    @GetMapping("/taxa/tree")
    public ApiResponse<Map<String, Object>> tree(@RequestParam(required = false) String kw) {
        return ApiResponse.success(speciesService.tree(kw));
    }

    @GuestAllowed
    @GetMapping("/taxa/{id}/path")
    public ApiResponse<List<Map<String, Object>>> path(@PathVariable Long id) {
        return ApiResponse.success(speciesService.path(id));
    }

    @PostMapping("/taxa")
    public ApiResponse<Map<String, Object>> createTaxon(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("新增成功", Map.of("id", speciesService.createTaxon(body)));
    }

    @PostMapping("/taxa/{id}/update")
    public ApiResponse<Void> updateTaxon(@PathVariable Long id,
                                         @RequestBody Map<String, Object> body) {
        speciesService.updateTaxon(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/taxa/{id}/delete")
    public ApiResponse<Void> deleteTaxon(@PathVariable Long id) {
        speciesService.deleteTaxon(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/taxa/batch-delete")
    public ApiResponse<BatchResult> batchDeleteTaxa(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", speciesService.batchDeleteTaxa(body.get("ids")));
    }

    // ---------------- 物种档案 ----------------

    @GuestAllowed
    @GetMapping("/page")
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(speciesService.page(request));
    }

    @GuestAllowed
    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options(@RequestParam(required = false) String kw) {
        return ApiResponse.success(speciesService.options(kw));
    }

    @GuestAllowed
    @GetMapping("/recommended")
    public ApiResponse<List<Map<String, Object>>> recommended(
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "6") int limit) {
        return ApiResponse.success(speciesService.recommended(category, limit));
    }

    @GuestAllowed
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(speciesService.detail(id));
    }

    @GuestAllowed
    @GetMapping("/{id}/graph")
    public ApiResponse<Map<String, Object>> graph(@PathVariable Long id) {
        return ApiResponse.success(speciesService.graph(id));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("新增成功", Map.of("id", speciesService.create(body)));
    }

    @PostMapping("/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        speciesService.update(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        speciesService.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", speciesService.batchDelete(body.get("ids")));
    }

    // ---------------- 收藏 ----------------

    @PostMapping("/{id}/favorite")
    public ApiResponse<Void> favorite(@PathVariable Long id) {
        speciesService.favorite(id);
        return ApiResponse.message("收藏成功");
    }

    @PostMapping("/{id}/unfavorite")
    public ApiResponse<Void> unfavorite(@PathVariable Long id) {
        speciesService.unfavorite(id);
        return ApiResponse.message("已取消收藏");
    }

    @GetMapping("/favorites")
    public ApiResponse<PageResult<Map<String, Object>>> favorites(HttpServletRequest request) {
        return ApiResponse.success(speciesService.favorites(request));
    }

    /** 请求体 ids 为物种 ID */
    @PostMapping("/favorites/batch-delete")
    public ApiResponse<BatchResult> batchUnfavorite(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量取消收藏完成",
                speciesService.batchUnfavorite(body.get("ids")));
    }

    // ---------------- 物种资料修改建议 ----------------

    @PostMapping("/{id}/changes")
    public ApiResponse<Void> proposeChange(@PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        speciesService.proposeChange(id, body);
        return ApiResponse.message("修改建议已提交，等待审核");
    }

    @GetMapping("/changes")
    public ApiResponse<PageResult<Map<String, Object>>> changes(HttpServletRequest request) {
        return ApiResponse.success(speciesService.changes(request));
    }

    @PostMapping("/changes/{id}/review")
    public ApiResponse<Void> reviewChange(@PathVariable Long id,
                                          @RequestBody Map<String, Object> body) {
        speciesService.reviewChange(id, String.valueOf(body.get("conclusion")),
                body.get("opinion") == null ? null : String.valueOf(body.get("opinion")));
        return ApiResponse.message("审核完成");
    }

    // ---------------- 样本 ----------------

    @GuestAllowed
    @GetMapping("/samples")
    public ApiResponse<PageResult<Map<String, Object>>> samples(HttpServletRequest request) {
        return ApiResponse.success(speciesService.samples(request));
    }

    @GetMapping("/samples/mine")
    public ApiResponse<PageResult<Map<String, Object>>> mySamples(HttpServletRequest request) {
        return ApiResponse.success(speciesService.mySamples(request));
    }

    @PostMapping("/samples")
    public ApiResponse<Map<String, Object>> addSample(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("样本已保存", Map.of("id", speciesService.addSample(body)));
    }

    @PostMapping("/samples/{id}/update")
    public ApiResponse<Void> updateSample(@PathVariable Long id,
                                          @RequestBody Map<String, Object> body) {
        speciesService.updateSample(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/samples/{id}/delete")
    public ApiResponse<Void> deleteSample(@PathVariable Long id) {
        speciesService.deleteSample(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/samples/batch-delete")
    public ApiResponse<BatchResult> batchDeleteSamples(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", speciesService.batchDeleteSamples(body.get("ids")));
    }

    // ---------------- 知识实体与关系 ----------------

    @GetMapping("/entities")
    public ApiResponse<PageResult<Map<String, Object>>> entities(HttpServletRequest request) {
        Current.require();
        return ApiResponse.success(speciesService.entities(request));
    }

    @PostMapping("/entities")
    public ApiResponse<Map<String, Object>> saveEntity(@RequestBody Map<String, Object> body) {
        Long id = body.get("id") == null ? null : Long.valueOf(String.valueOf(body.get("id")));
        return ApiResponse.success("保存成功", Map.of("id", speciesService.saveEntity(id, body)));
    }

    @PostMapping("/entities/{id}/delete")
    public ApiResponse<Void> deleteEntity(@PathVariable Long id) {
        speciesService.deleteEntity(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/entities/batch-delete")
    public ApiResponse<BatchResult> batchDeleteEntities(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成",
                speciesService.batchDeleteEntities(body.get("ids")));
    }

    @GetMapping("/relations")
    public ApiResponse<PageResult<Map<String, Object>>> relations(HttpServletRequest request) {
        Current.require();
        return ApiResponse.success(speciesService.relations(request));
    }

    @PostMapping("/relations")
    public ApiResponse<Map<String, Object>> saveRelation(@RequestBody Map<String, Object> body) {
        Long id = body.get("id") == null ? null : Long.valueOf(String.valueOf(body.get("id")));
        return ApiResponse.success("保存成功", Map.of("id", speciesService.saveRelation(id, body)));
    }

    @PostMapping("/relations/{id}/delete")
    public ApiResponse<Void> deleteRelation(@PathVariable Long id) {
        speciesService.deleteRelation(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/relations/batch-delete")
    public ApiResponse<BatchResult> batchDeleteRelations(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成",
                speciesService.batchDeleteRelations(body.get("ids")));
    }
}
