package com.senzhi.common.controller;

import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.web.HomeService;
import com.senzhi.common.web.Menus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;

/**
 * 桌面端页面路由。JSP 位于 WEB-INF/views 下不能直接访问，
 * 必须经过本控制器并由 AuthInterceptor 鉴权（标注 @GuestAllowed 的页面除外）。
 * 有同名 JSP 的页面使用该 JSP 渲染，其余页面使用统一骨架 pages/shell.jsp，
 * 由 static/js/{模块}/{页面}.js 加载内容。
 */
@Controller
public class PageController {

    private final HomeService homeService;

    public PageController(HomeService homeService) {
        this.homeService = homeService;
    }

    /** 游客可浏览的公开页面：首页、图鉴、样本库、社区、问答、已公开专家问答 */
    @GuestAllowed
    @GetMapping({"/", "/pages/home/index", "/pages/species/index", "/pages/species/samples",
            "/pages/species/detail", "/pages/community/index", "/pages/community/detail",
            "/pages/qa/index", "/pages/qa/detail", "/pages/expert/index"})
    public String publicPage(HttpServletRequest request, Model model) {
        return resolve(request, model);
    }

    /** 门户首页数据的 JSON 形式，供移动端首页使用（与桌面首页 JSP 读取同一份数据） */
    @GuestAllowed
    @GetMapping("/api/home/portal")
    @ResponseBody
    public java.util.Map<String, Object> portal() {
        return homeService.portal();
    }

    /** 其余页面均须登录 */
    @GetMapping("/pages/{mod}/{page}")
    public String page(HttpServletRequest request, Model model) {
        return resolve(request, model);
    }

    private String resolve(HttpServletRequest request, Model model) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("/".equals(path)) {
            // 根路径直接进首页，避免下面按 "/" 切分时被判为非法路径
            path = "/pages/home/index";
        }
        String[] parts = path.split("/");
        if (parts.length != 4 || !parts[2].matches("[a-z0-9][a-z0-9-]{0,31}")
                || !parts[3].matches("[a-z0-9][a-z0-9-]{0,31}")) {
            throw BizException.notFound("页面不存在");
        }
        String view = path.substring(1);
        model.addAttribute("title", Menus.titleOf(path));
        model.addAttribute("mod", parts[2]);
        model.addAttribute("page", parts[3]);
        model.addAttribute("tip", "页面加载中…");
        // 模块内有多个页面共用的脚本时放在 static/js/{模块}/common.js
        model.addAttribute("modCommon", hasStatic(request, "/static/js/" + parts[2] + "/common.js"));
        model.addAttribute("defaultPageSize", defaultPageSize(request));
        if ("/pages/home/index".equals(path)) {
            model.addAttribute("noSidebar", true);
            model.addAttribute("portal", homeService.portal());
        }
        return hasJsp(request, view) ? view : "pages/shell";
    }

    /** 是否存在与路径同名的 JSP 页面 */
    private boolean hasJsp(HttpServletRequest request, String view) {
        try {
            return request.getServletContext().getResource("/WEB-INF/views/" + view + ".jsp") != null;
        } catch (java.net.MalformedURLException ex) {
            return false;
        }
    }

    private boolean hasStatic(HttpServletRequest request, String path) {
        try {
            return request.getServletContext().getResource(path) != null;
        } catch (java.net.MalformedURLException ex) {
            return false;
        }
    }

    /** Cookie 只保存非敏感偏好：列表每页条数 */
    private int defaultPageSize(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if ("sz_page_size".equals(c.getName())) {
                    try {
                        int n = Integer.parseInt(c.getValue());
                        if (n >= 5 && n <= 100) {
                            return n;
                        }
                    } catch (NumberFormatException ignored) {
                        // 非法偏好值忽略，使用默认
                    }
                }
            }
        }
        return 10;
    }
}
