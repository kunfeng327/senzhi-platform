package com.senzhi.common.web;

import com.senzhi.common.file.FileService;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 门户首页数据：由首页 JSP 通过 JSTL 直接渲染 */
@Service
public class HomeService {

    private final HomeMapper mapper;
    private final FileService fileService;

    public HomeService(HomeMapper mapper, FileService fileService) {
        this.mapper = mapper;
        this.fileService = fileService;
    }

    public Map<String, Object> portal() {
        Map<String, Object> out = new HashMap<>();
        out.put("stats", mapper.stats());
        List<Map<String, Object>> species = mapper.recommendedSpecies(6);
        fileService.decorate(species, "stored_name", "image_url");
        out.put("species", species);
        out.put("posts", mapper.latestPosts(6));
        out.put("announcements", mapper.announcements(5));
        out.put("questions", mapper.publicQuestions(6));
        out.put("observations", mapper.publicObservations(8));
        return out;
    }
}
