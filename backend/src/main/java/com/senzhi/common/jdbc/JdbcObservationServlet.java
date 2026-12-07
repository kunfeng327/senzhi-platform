package com.senzhi.common.jdbc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.senzhi.auth.service.AuthService;
import com.senzhi.common.auth.AuthInterceptor;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.web.SpringContext;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import javax.servlet.ServletConfig;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import javax.sql.DataSource;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 课程练习：手写 Servlet + JSP + JavaBean + 原生 JDBC 维护观察记录。
 * 不经过 Spring MVC 与 MyBatis，用来对照说明各作用域与基础 JDBC 的用法。
 * <ul>
 *   <li>request 作用域：列表数据、当前用户、表单回显；</li>
 *   <li>session 作用域：重定向后只显示一次的提示（flash）、校验失败时的表单回显；</li>
 *   <li>application 作用域：练习页累计访问次数、状态字典。</li>
 * </ul>
 * 写操作（新增、修改、删除）仅系统管理员可用，其余登录用户只能查看本人记录。
 */
public class JdbcObservationServlet extends HttpServlet {

    private static final int PAGE_SIZE = 8;
    private static final String FLASH = "jdbcFlash";
    private static final String FORM = "jdbcForm";
    private static final String ERRORS = "jdbcErrors";
    private static final String VISITS = "jdbcVisitCount";
    private static final String LABELS = "jdbcStatusLabels";

    private JdbcObservationDao dao;
    private AuthService authService;
    private ObjectMapper objectMapper;

    @Override
    public void init(ServletConfig config) throws ServletException {
        super.init(config);
        // 本 Servlet 由 web.xml 声明、不受 Spring 管理，从容器中取出已配置的 DataSource
        ApplicationContext ctx = WebApplicationContextUtils
                .getWebApplicationContext(config.getServletContext());
        if (ctx == null) {
            // 工程没有 ContextLoaderListener，容器由 DispatcherServlet 创建，只能从静态持有者取
            ctx = SpringContext.get();
        }
        if (ctx == null) {
            throw new ServletException("Spring 容器尚未初始化，无法获取 DataSource");
        }
        dao = new JdbcObservationDao(ctx.getBean(DataSource.class));
        authService = ctx.getBean(AuthService.class);
        objectMapper = ctx.getBean("jsonObjectMapper", ObjectMapper.class);
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("DRAFT", "草稿");
        labels.put("SUBMITTED", "待复核");
        labels.put("NEED_FIX", "待补充");
        labels.put("APPROVED", "已确认");
        config.getServletContext().setAttribute(LABELS, labels);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        LoginUser me = requireLogin(request, response);
        if (me == null) {
            return;
        }
        request.setAttribute("loginUser", me);
        request.setAttribute("meJson", objectMapper.writeValueAsString(me));
        // application 作用域示例：所有用户共享的练习页访问次数
        synchronized (getServletContext()) {
            Integer visits = (Integer) getServletContext().getAttribute(VISITS);
            getServletContext().setAttribute(VISITS, visits == null ? 1 : visits + 1);
        }

        String path = pathInfo(request);
        if ("edit".equals(path)) {
            edit(request, response, me);
        } else {
            list(request, response, me);
        }
    }

    /** 列表页：数据放 request 作用域，提示信息从 session 中取出后立即清除 */
    private void list(HttpServletRequest request, HttpServletResponse response, LoginUser me)
            throws ServletException, IOException {
        String kw = trim(request.getParameter("kw"));
        int pageNum = parseInt(request.getParameter("pageNum"), 1);
        boolean admin = me.isAdmin();
        long total = dao.count(me.getId(), admin, kw);
        int pages = (int) Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        pageNum = Math.min(Math.max(1, pageNum), pages);

        HttpSession session = request.getSession();
        request.setAttribute("posts", dao.page(me.getId(), admin, kw, (pageNum - 1) * PAGE_SIZE, PAGE_SIZE));
        request.setAttribute("total", total);
        request.setAttribute("pageNum", pageNum);
        request.setAttribute("pages", pages);
        request.setAttribute("kw", kw);
        request.setAttribute("canEdit", admin);
        request.setAttribute("statusLabels", getServletContext().getAttribute(LABELS));
        request.setAttribute("flash", session.getAttribute(FLASH));
        session.removeAttribute(FLASH);
        forward(request, response, "/WEB-INF/views/jdbc/observations.jsp");
    }

    /** 编辑页：有 id 时加载数据；校验失败时优先回显 session 中保存的表单 */
    private void edit(HttpServletRequest request, HttpServletResponse response, LoginUser me)
            throws ServletException, IOException {
        if (!me.isAdmin()) {
            deny(request, response, "观察记录的新增与修改仅系统管理员可用");
            return;
        }
        HttpSession session = request.getSession();
        JdbcObservation form = (JdbcObservation) session.getAttribute(FORM);
        @SuppressWarnings("unchecked")
        List<String> errors = (List<String>) session.getAttribute(ERRORS);
        session.removeAttribute(FORM);
        session.removeAttribute(ERRORS);
        Long id = parseLong(request.getParameter("id"));
        if (form == null) {
            form = id == null ? new JdbcObservation() : dao.findById(id);
            if (form == null) {
                deny(request, response, "观察记录不存在或已删除");
                return;
            }
        }
        if (form.getObserveDate() == null) {
            form.setObserveDate(LocalDate.now().toString());
        }
        if (form.getQuantity() == null) {
            form.setQuantity(1);
        }
        if (form.getStatus() == null) {
            form.setStatus("DRAFT");
        }
        request.setAttribute("post", form);
        request.setAttribute("errors", errors == null ? new ArrayList<>() : errors);
        request.setAttribute("speciesOptions", dao.speciesOptions());
        request.setAttribute("statusLabels", getServletContext().getAttribute(LABELS));
        forward(request, response, "/WEB-INF/views/jdbc/observation-form.jsp");
    }

    /** 保存（新增或修改）：校验失败把表单放回 session 后重定向回编辑页，成功后重定向回列表页 */
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        LoginUser me = requireLogin(request, response);
        if (me == null) {
            return;
        }
        request.setAttribute("loginUser", me);
        request.setAttribute("meJson", objectMapper.writeValueAsString(me));
        String path = pathInfo(request);
        if (!me.isAdmin()) {
            deny(request, response, "观察记录的新增、修改与删除仅系统管理员可用");
            return;
        }
        if ("delete".equals(path)) {
            Long id = parseLong(request.getParameter("id"));
            if (id != null && dao.delete(id) > 0) {
                request.getSession().setAttribute(FLASH, "删除成功");
            }
            response.sendRedirect(request.getContextPath() + "/jdbc/observations");
            return;
        }
        save(request, response, me);
    }

    private void save(HttpServletRequest request, HttpServletResponse response, LoginUser me)
            throws IOException {
        JdbcObservation form = new JdbcObservation();
        form.setId(parseLong(request.getParameter("id")));
        form.setSpeciesId(parseLong(request.getParameter("speciesId")));
        form.setObserveDate(trim(request.getParameter("observeDate")));
        form.setHabitat(trim(request.getParameter("habitat")));
        form.setBehavior(trim(request.getParameter("behavior")));
        form.setDescription(trim(request.getParameter("description")));
        form.setStatus(trim(request.getParameter("status")));
        String quantityText = trim(request.getParameter("quantity"));

        List<String> errors = new ArrayList<>();
        try {
            int quantity = Integer.parseInt(quantityText == null ? "" : quantityText);
            if (quantity < 1 || quantity > 99999) {
                errors.add("数量必须是 1 ~ 99999 之间的整数");
            }
            form.setQuantity(quantity);
        } catch (NumberFormatException e) {
            errors.add("数量必须是 1 ~ 99999 之间的整数");
        }
        if (form.getObserveDate() == null) {
            errors.add("请选择观察日期");
        } else {
            try {
                if (LocalDate.parse(form.getObserveDate()).isAfter(LocalDate.now())) {
                    errors.add("观察日期不能晚于今天");
                }
            } catch (DateTimeParseException e) {
                errors.add("观察日期格式应为 yyyy-MM-dd");
            }
        }
        if (form.getHabitat() != null && form.getHabitat().length() > 64) {
            errors.add("生境不能超过 64 个字");
        }
        if (form.getBehavior() != null && form.getBehavior().length() > 255) {
            errors.add("行为不能超过 255 个字");
        }
        if (form.getDescription() != null && form.getDescription().length() > 1000) {
            errors.add("说明不能超过 1000 个字");
        }
        Set<String> statuses = Set.of("DRAFT", "SUBMITTED", "NEED_FIX", "APPROVED");
        // Set.of 产生的不可变集合不接受 null 查询，必须先判空
        if (form.getStatus() == null || !statuses.contains(form.getStatus())) {
            errors.add("状态不合法");
        }

        HttpSession session = request.getSession();
        if (!errors.isEmpty()) {
            // 校验失败：表单与错误信息放 session，重定向后仍能回显
            session.setAttribute(FORM, form);
            session.setAttribute(ERRORS, errors);
            response.sendRedirect(request.getContextPath() + "/jdbc/observations/edit"
                    + (form.getId() == null ? "" : "?id=" + form.getId()));
            return;
        }
        boolean create = form.getId() == null;
        if (create) {
            form.setId(dao.insert(form, me.getId()));
        } else {
            dao.update(form);
        }
        session.setAttribute(FLASH, create ? "新增成功" : "修改成功");
        response.sendRedirect(request.getContextPath() + "/jdbc/observations");
    }

    /** JDBC 入口不经过拦截器，这里按同样的规则检查会话：未登录跳转登录页并带回跳地址 */
    private LoginUser requireLogin(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        HttpSession session = request.getSession(false);
        Long userId = session == null ? null : (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        if (userId != null) {
            com.senzhi.auth.entity.User user = authService.findActiveUser(userId);
            if (user != null) {
                return authService.toLoginUser(user);
            }
            session.invalidate();
        }
        response.sendRedirect(request.getContextPath() + "/login.jsp?redirect="
                + java.net.URLEncoder.encode("/jdbc/observations", "UTF-8"));
        return null;
    }

    private void deny(HttpServletRequest request, HttpServletResponse response, String message)
            throws ServletException, IOException {
        request.setAttribute("title", "JDBC 观察记录练习");
        request.setAttribute("denyMessage", message);
        forward(request, response, "/WEB-INF/views/jdbc/observations.jsp");
    }

    private void forward(HttpServletRequest request, HttpServletResponse response, String view)
            throws ServletException, IOException {
        request.setAttribute("title", "JDBC 观察记录练习");
        // 页面里的表单 action、分页与编辑链接都写成 ${ctx}/jdbc/...，
        // 不设这个属性会解析成 /jdbc/...（丢掉 /senzhi），点查询或翻页就 404
        request.setAttribute("ctx", request.getContextPath());
        request.getRequestDispatcher(view).forward(request, response);
    }

    private String pathInfo(HttpServletRequest request) {
        String info = request.getPathInfo();
        return info == null || info.equals("/") ? "" : info.substring(1);
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Long parseLong(String value) {
        try {
            return value == null || value.isBlank() ? null : Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int parseInt(String value, int defaultValue) {
        try {
            return value == null || value.isBlank() ? defaultValue : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
