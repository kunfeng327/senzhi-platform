package com.senzhi.common.file;

import lombok.Data;

import java.util.Date;

/** 上传文件：服务端生成文件名，按访问范围控制下载 */
@Data
public class Attachment {

    private Long id;
    private String storedName;
    private String originalName;
    private String path;
    private String mediaType;
    private String contentType;
    private Long size;
    private Long uploaderId;
    private String visibility;
    private Date createdAt;
    private Integer isDeleted;

    /** 访问地址，由 FileService 填充 */
    private String url;
}
