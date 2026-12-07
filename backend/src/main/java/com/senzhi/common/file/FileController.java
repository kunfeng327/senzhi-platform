package com.senzhi.common.file;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

@Controller
public class FileController {

    private final FileService fileService;

    public FileController(FileService fileService) {
        this.fileService = fileService;
    }

    /** 表单上传（multipart/form-data），返回附件记录 */
    @PostMapping("/api/files/upload")
    @ResponseBody
    public ApiResponse<Attachment> upload(@RequestParam("file") MultipartFile file,
                                          @RequestParam(value = "visibility", required = false)
                                          String visibility) {
        return ApiResponse.success("上传成功", fileService.store(file, visibility));
    }

    @GetMapping("/api/files/{id}")
    @ResponseBody
    public ApiResponse<Attachment> get(@PathVariable Long id) {
        return ApiResponse.success(fileService.get(id));
    }

    @GetMapping("/api/files")
    @ResponseBody
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(fileService.page(
                com.senzhi.common.util.Queries.scoped(request, com.senzhi.common.auth.Current.require(),
                        "a.uploader_id", "a.uploader_id")));
    }

    @PostMapping("/api/files/batch-delete")
    @ResponseBody
    public ApiResponse<com.senzhi.common.util.BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", fileService.batchDelete(body.get("ids")));
    }

    @PostMapping("/api/files/{id}/delete")
    @ResponseBody
    public ApiResponse<Void> delete(@PathVariable Long id) {
        var me = com.senzhi.common.auth.Current.require();
        String reason = fileService.delete(id, me);
        if (reason != null) {
            throw com.senzhi.common.exception.BizException.conflict(reason);
        }
        return ApiResponse.message("删除成功");
    }

    /** 文件访问：PUBLIC 任何人可读，PRIVATE 须登录并具备权限（由 FileService 判断） */
    @com.senzhi.common.auth.GuestAllowed
    @GetMapping("/files/{storedName}")
    public ResponseEntity<Resource> download(@PathVariable String storedName,
                                             HttpServletRequest request) throws Exception {
        Attachment att = fileService.loadForDownload(storedName);
        java.nio.file.Path path = fileService.pathOf(att);
        if (!Files.exists(path)) {
            return ResponseEntity.notFound().build();
        }
        String type = att.getContentType();
        MediaType mediaType = type == null ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(type);
        String download = request.getParameter("download");
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .contentLength(Files.size(path))
                .contentType(mediaType);
        if (download != null) {
            builder.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''"
                    + URLEncoder.encode(att.getOriginalName(), StandardCharsets.UTF_8));
        }
        return builder.body(new FileSystemResource(path));
    }
}
