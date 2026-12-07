<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  通用页面骨架：各业务页面由 static/js/模块/页面.js 渲染内容，
  页面本身仍经过 PageController 与鉴权拦截器，不能绕过登录直接访问。
--%>
<c:set var="title" value="${title}" scope="request"/>
<jsp:include page="/WEB-INF/views/common/head.jsp"/>
<main class="sz-main">
    <div id="sz-page" class="sz-page"><c:out value="${tip}"/></div>
</main>
<jsp:include page="/WEB-INF/views/common/scripts.jsp"/>
<c:if test="${modCommon}"><script src="${pageContext.request.contextPath}/static/js/${requestScope['mod']}/common.js"></script></c:if>
<script src="${pageContext.request.contextPath}/static/js/${requestScope['mod']}/${requestScope['page']}.js"></script>
</body>
</html>
