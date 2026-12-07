<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%-- 最左侧功能树：menus 为 JavaBean，按当前用户角色输出可见菜单 --%>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<aside class="sz-sidebar">
    <c:forEach var="g" items="${menus.groups}">
        <details class="sz-nav-group" open>
            <summary><c:out value="${g.title}"/></summary>
            <c:forEach var="item" items="${g.items}">
                <a href="${ctx}${item.path}" class="${current == item.path ? 'active' : ''}"><c:out value="${item.title}"/></a>
            </c:forEach>
        </details>
    </c:forEach>
</aside>
