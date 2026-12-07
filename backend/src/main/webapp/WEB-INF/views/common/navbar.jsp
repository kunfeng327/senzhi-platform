<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%-- 顶部导航：登录后右侧显示用户姓名，点击可查看并编辑个人信息 --%>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<header class="sz-topbar">
    <a class="sz-brand" href="${ctx}/">森知<small>野生动植物识别与知识服务平台</small></a>
    <nav class="sz-top-links">
        <a href="${ctx}/pages/home/index" class="${current == '/pages/home/index' ? 'active' : ''}">首页</a>
        <a href="${ctx}/pages/species/index" class="${current.startsWith('/pages/species') ? 'active' : ''}">识图 · 知识</a>
        <a href="${ctx}/pages/qa/index" class="${current.startsWith('/pages/qa') ? 'active' : ''}">知道问答</a>
        <a href="${ctx}/pages/community/index" class="${current.startsWith('/pages/community') ? 'active' : ''}">社区交流</a>
        <a href="${ctx}/pages/expert/index" class="${current.startsWith('/pages/expert') ? 'active' : ''}">专家问答</a>
        <c:if test="${not empty loginUser}">
            <a href="${ctx}/pages/identify/index" class="${current.startsWith('/pages/identify') ? 'active' : ''}">识图知音</a>
            <a href="${ctx}/pages/task/index" class="${current.startsWith('/pages/task') || current.startsWith('/pages/area') ? 'active' : ''}">野外作业</a>
        </c:if>
    </nav>
    <div class="sz-user">
        <c:choose>
            <c:when test="${not empty loginUser}">
                <span id="sz-unread" class="badge text-bg-light" title="未读通知" style="display:none"></span>
                <a class="btn btn-sm" href="${ctx}/pages/auth/profile" title="查看并编辑基本信息">
                    <c:out value="${menus.displayName}"/>（<c:out value="${loginUser.username}"/>）
                </a>
                <button type="button" class="btn btn-sm" id="sz-logout">退出系统</button>
            </c:when>
            <c:otherwise>
                <a class="btn btn-sm" href="${ctx}/login.jsp">登录 / 注册</a>
            </c:otherwise>
        </c:choose>
    </div>
</header>
