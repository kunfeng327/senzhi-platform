package com.senzhi.community.controller;

import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.community.entity.Post;
import com.senzhi.community.mapper.PostMapper;
import com.senzhi.community.service.PostService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import javax.servlet.ServletContext;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSP 动态列表与编辑页（课程知识点示例）：页面由 JSTL 直接渲染服务端数据，不使用 sz-list.js。
 * 体现四种数据传递方式：
 *   request 作用域     —— 列表数据 posts、总数 total、提示 flash；
 *   session 作用域    —— 保存成功后的一次性提示 flash，列表页读取后立即清除；
 *   application 作用域 —— 全站累计发帖数 postTotal 与列表页访问次数 postViewCount；
 *   JavaBean          —— 表单字段绑定到 Post 对象，编辑页通过 ${post.title} 等读取。
 */
@Controller
@RequestMapping("/pages/community")
public class CommunityJspController {

    private final PostService postService;
    private final PostMapper postMapper;

    public CommunityJspController(PostService postService, PostMapper postMapper) {
        this.postService = postService;
        this.postMapper = postMapper;
    }

    /** JSP 动态列表：支持 pageNum、pageSize、kw、category 参数 */
    @GetMapping("/jsp-list")
    public String list(HttpServletRequest request, Model model, HttpSession session) {
        LoginUser me = Current.require();
        PageResult<Map<String, Object>> page = postService.jspPage(request, me);
        // request 作用域：仅本次请求内有效
        model.addAttribute("posts", page.getList());
        model.addAttribute("total", page.getTotal());
        model.addAttribute("pageNum", page.getPageNum());
        model.addAttribute("pageSize", page.getPageSize());
        model.addAttribute("pages", (int) Math.max(1, Math.ceil((double) page.getTotal() / page.getPageSize())));
        model.addAttribute("kw", request.getParameter("kw") == null ? "" : request.getParameter("kw"));
        model.addAttribute("category", request.getParameter("category") == null ? "" : request.getParameter("category"));
        model.addAttribute("categoryNames", PostService.CATEGORY_NAMES);
        model.addAttribute("statusNames", PostService.STATUS_NAMES);

        // session 作用域：读取上一次保存后留下的一次性提示，读完即删
        Object flash = session.getAttribute("flash");
        if (flash != null) {
            model.addAttribute("flash", flash);
            model.addAttribute("flashError", Boolean.TRUE.equals(session.getAttribute("flashError")));
            session.removeAttribute("flash");
            session.removeAttribute("flashError");
        }

        // application 作用域：全体用户共享，应用重启后清零
        ServletContext application = request.getServletContext();
        Integer views = (Integer) application.getAttribute("postViewCount");
        application.setAttribute("postViewCount", views == null ? 1 : views + 1);
        application.setAttribute("postTotal", postMapper.countAll());
        return "pages/community/jsp-list";
    }

    /** JSP 编辑页：新建时 post 为空 JavaBean，修改时装入已有帖子 */
    @GetMapping("/jsp-edit")
    public String edit(@RequestParam(required = false) Long id, Model model) {
        LoginUser me = Current.require();
        Post post = new Post();
        post.setCategory("NOTE");
        if (id != null) {
            post = postService.get(id);
            // 只能编辑本人发布的分享
            if (!me.isAdmin() && !me.getId().equals(post.getAuthorId())) {
                throw BizException.forbidden("只能编辑本人发布的分享");
            }
        }
        model.addAttribute("post", post);
        model.addAttribute("categoryNames", PostService.CATEGORY_NAMES);
        return "pages/community/jsp-edit";
    }

    /**
     * 处理表单提交：@RequestParam 绑定字段到 JavaBean Post，保存后重定向回列表页，
     * 成功提示通过 session 一次性传递（重定向后 request 作用域数据会丢失）。
     */
    @PostMapping("/jsp-save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam(required = false) String title,
                       @RequestParam(required = false) String category,
                       @RequestParam(required = false) String content,
                       @RequestParam(required = false, defaultValue = "0") String asDraft,
                       HttpSession session) {
        Post form = new Post();
        form.setId(id);
        form.setTitle(title);
        form.setCategory(category);
        form.setContent(content);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", form.getTitle());
        body.put("category", form.getCategory());
        body.put("content", form.getContent());
        body.put("asDraft", asDraft);
        try {
            if (id == null) {
                postService.create(body);
            } else {
                postService.update(id, body);
            }
        } catch (BizException ex) {
            // 校验失败：把原因放回 session，回到编辑页提示
            session.setAttribute("flash", ex.getMessage());
            session.setAttribute("flashError", Boolean.TRUE);
            return "redirect:/pages/community/jsp-edit" + (id == null ? "" : "?id=" + id);
        }
        boolean draft = id == null && "1".equals(asDraft);
        session.setAttribute("flash", id == null
                ? (draft ? "草稿已保存" : "分享已提交审核")
                : "分享已保存" + ("PUBLISHED".equals(postService.get(id).getStatus()) ? "，修改内容待管理员审核后生效" : ""));
        session.setAttribute("flashError", Boolean.FALSE);
        return "redirect:/pages/community/jsp-list";
    }
}
