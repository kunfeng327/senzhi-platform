package com.senzhi.common.auth;

import com.senzhi.auth.entity.User;
import com.senzhi.auth.service.AuthService;
import com.senzhi.common.response.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;

/**
 * 登录鉴权拦截器。
 * 1. 会话中有 userId 则从数据库重新加载用户与角色（禁用、降权即时生效）；
 * 2. 未登录访问受限 API 返回 401，访问受限页面跳转登录页并带回跳地址。
 */
public class AuthInterceptor implements HandlerInterceptor {

    public static final String SESSION_USER_ID = "userId";

    private final AuthService authService;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(AuthService authService, ObjectMapper objectMapper) {
        this.authService = authService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) throws Exception {
        // 静态资源与登录页不参与鉴权，否则 CSS/JS 会被重定向成登录页 HTML
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith("/static/") || path.startsWith("/m/")
                || path.equals("/login.jsp") || path.equals("/favicon.ico")) {
            return true;
        }

        HttpSession session = request.getSession(false);
        Long userId = session == null ? null : (Long) session.getAttribute(SESSION_USER_ID);
        LoginUser me = null;
        if (userId != null) {
            User user = authService.findActiveUser(userId);
            if (user == null) {
                // 账号被禁用或删除：销毁会话
                session.invalidate();
            } else {
                me = authService.toLoginUser(user);
            }
        }
        request.setAttribute(Current.ATTR, me);

        boolean guestAllowed = handler instanceof HandlerMethod
                && ((HandlerMethod) handler).hasMethodAnnotation(GuestAllowed.class);

        if (me != null || guestAllowed) {
            return true;
        }
        if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            response.setStatus(401);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(objectMapper.writeValueAsString(
                    ApiResponse.error(401, "请先登录")));
        } else {
            response.sendRedirect(request.getContextPath()
                    + "/login.jsp?redirect=" + java.net.URLEncoder.encode(
                    request.getRequestURI().substring(request.getContextPath().length()),
                    StandardCharsets.UTF_8));
        }
        return false;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response,
                           Object handler, ModelAndView modelAndView) throws Exception {
        // JSP 页面通过 request 作用域读取当前用户
        if (modelAndView != null && modelAndView.getViewName() != null
                && !modelAndView.getViewName().startsWith("redirect:")) {
            LoginUser me = (LoginUser) request.getAttribute(Current.ATTR);
            modelAndView.addObject("me", me);
            modelAndView.addObject("meJson", me == null ? null : objectMapper.writeValueAsString(me));
        }
    }

    /** 供 JDBC Servlet 等非 MVC 入口复用会话校验 */
    public static LoginUser loginOf(HttpServletRequest request) {
        return (LoginUser) request.getAttribute(Current.ATTR);
    }
}
