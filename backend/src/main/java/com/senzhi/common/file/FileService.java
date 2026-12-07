package com.senzhi.common.file;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 文件上传：类型与大小在页面和服务端执行一致的检查，服务端生成安全文件名。
 * 图片 JPG/JPEG/PNG 不超过 10MB；音频 WAV/MP3 不超过 30MB。
 */
@Service
public class FileService {

    public static final long IMAGE_MAX = 10L * 1024 * 1024;
    public static final long AUDIO_MAX = 30L * 1024 * 1024;

    private final AttachmentMapper mapper;
    private final Path uploadDir;

    @Autowired
    public FileService(AttachmentMapper mapper, @Qualifier("uploadDir") String uploadDir) {
        this.mapper = mapper;
        this.uploadDir = Paths.get(uploadDir);
    }

    @Transactional
    public Attachment store(MultipartFile file, String visibility) {
        LoginUser me = Current.require();
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要上传的文件");
        }
        String original = Paths.get(file.getOriginalFilename() == null ? "" :
                file.getOriginalFilename()).getFileName().toString();
        String ext = extOf(original);
        String mediaType = mediaTypeOf(ext);
        long limit = "AUDIO".equals(mediaType) ? AUDIO_MAX : IMAGE_MAX;
        if (!"IMAGE".equals(mediaType) && !"AUDIO".equals(mediaType)) {
            throw BizException.badRequest("仅支持 JPG、JPEG、PNG 图片或 WAV、MP3 音频");
        }
        if (file.getSize() > limit) {
            throw BizException.badRequest("文件超过大小限制（图片最大 10MB，音频最大 30MB）");
        }
        try {
            checkSignature(file.getBytes(), ext);
        } catch (IOException ex) {
            throw BizException.badRequest("文件读取失败");
        }

        String storedName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        String day = LocalDate.now().toString().replace("-", "");
        Path dir = uploadDir.resolve(day);
        try {
            Files.createDirectories(dir);
            Files.copy(file.getInputStream(), dir.resolve(storedName), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new RuntimeException("保存文件失败", ex);
        }

        Attachment att = new Attachment();
        att.setStoredName(storedName);
        att.setOriginalName(original);
        att.setPath(day + "/" + storedName);
        att.setMediaType(mediaType);
        att.setContentType(file.getContentType());
        att.setSize(file.getSize());
        att.setUploaderId(me.getId());
        att.setVisibility("PUBLIC".equalsIgnoreCase(visibility) ? "PUBLIC" : "PRIVATE");
        mapper.insert(att);
        return withUrl(att);
    }

    /** 根据扩展名判断介质类型 */
    public static String mediaTypeOf(String ext) {
        return switch (ext) {
            case "jpg", "jpeg", "png" -> "IMAGE";
            case "wav", "mp3" -> "AUDIO";
            default -> "DOC";
        };
    }

    private static String extOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 文件头校验：扩展名与实际内容一致才接受 */
    private static void checkSignature(byte[] head, String ext) throws IOException {
        boolean ok = switch (ext) {
            case "jpg", "jpeg" -> head.length > 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8;
            case "png" -> head.length > 8 && (head[0] & 0xFF) == 0x89 && head[1] == 'P'
                    && head[2] == 'N' && head[3] == 'G';
            case "wav" -> head.length > 12 && head[0] == 'R' && head[1] == 'I'
                    && head[2] == 'F' && head[3] == 'F' && head[8] == 'W' && head[9] == 'A'
                    && head[10] == 'V' && head[11] == 'E';
            case "mp3" -> head.length > 3 && ((head[0] == 'I' && head[1] == 'D' && head[2] == '3')
                    || ((head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0));
            default -> false;
        };
        if (!ok) {
            throw BizException.badRequest("文件内容与扩展名不符，请上传合法的图片或音频文件");
        }
    }

    public Attachment withUrl(Attachment att) {
        if (att != null) {
            att.setUrl(Current.baseUrl() + "/files/" + att.getStoredName());
        }
        return att;
    }

    /** 文件下载访问控制：公开文件任何人可读，私有文件须登录且为上传者或管理员 */
    public Attachment loadForDownload(String storedName) {
        Attachment att = mapper.selectByStoredName(storedName);
        if (att == null) {
            throw BizException.notFound("文件不存在");
        }
        LoginUser me = Current.get();
        if ("PUBLIC".equals(att.getVisibility())) {
            return att;
        }
        if (me == null) {
            throw new BizException(401, "请先登录");
        }
        if (!me.isAdmin() && !me.getId().equals(att.getUploaderId())) {
            throw BizException.forbidden("无权访问该文件");
        }
        return att;
    }

    public Path pathOf(Attachment att) {
        return uploadDir.resolve(att.getPath());
    }

    public Attachment get(Long id) {
        Attachment att = mapper.selectById(id);
        if (att == null) {
            throw BizException.notFound("文件不存在");
        }
        return withUrl(att);
    }

    public Attachment find(Long id) {
        return id == null ? null : withUrl(mapper.selectById(id));
    }

    public List<Attachment> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectByIds(ids).stream().map(this::withUrl).toList();
    }

    public PageResult<Map<String, Object>> page(Map<String, Object> p) {
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> mapper.count(p), page -> mapper.page(p));
        for (Map<String, Object> row : result.getList()) {
            row.put("url", Current.baseUrl() + "/files/" + row.get("stored_name"));
        }
        return result;
    }

    /** 把已上传的文件关联到业务对象 */
    @Transactional
    public void relate(String bizType, Long bizId, List<Long> attachmentIds) {
        if (attachmentIds == null) {
            return;
        }
        for (Long attId : attachmentIds) {
            if (attId != null) {
                mapper.insertRelation(bizType, bizId, attId);
            }
        }
    }

    public List<Map<String, Object>> relations(String bizType, Long bizId) {
        List<Map<String, Object>> rows = mapper.relations(bizType, bizId);
        for (Map<String, Object> row : rows) {
            row.put("url", Current.baseUrl() + "/files/" + row.get("stored_name"));
        }
        return rows;
    }

    /** 为查询结果行补充文件访问地址 */
    public void decorate(List<Map<String, Object>> rows, String storedColumn, String urlColumn) {
        for (Map<String, Object> row : rows) {
            Object stored = row.get(storedColumn);
            row.put(urlColumn, stored == null ? null : Current.baseUrl() + "/files/" + stored);
        }
    }

    /** 已关联业务数据的文件不能删除，避免破坏历史记录 */
    @Transactional
    public String delete(Long id, LoginUser me) {
        Attachment att = mapper.selectById(id);
        if (att == null) {
            return "文件不存在";
        }
        if (!me.isAdmin() && !me.getId().equals(att.getUploaderId())) {
            return "只能删除本人上传的文件";
        }
        if (mapper.countRelations(id) > 0) {
            return "文件已关联业务数据，不能删除";
        }
        mapper.logicDelete(id);
        return null;
    }

    @OpLog(value = "批量删除文件", bizType = "FILE")
    public BatchResult batchDelete(List<Long> ids) {
        LoginUser me = Current.require();
        return BatchResult.run(ids, id -> delete(id, me));
    }
}
