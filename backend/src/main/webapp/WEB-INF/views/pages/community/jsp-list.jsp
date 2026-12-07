<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  JSP 动态列表示例（课程知识点）：由 JSTL 直接渲染服务端数据，不使用 sz-list.js。
    request 作用域：posts（帖子列表）、total（总数）、pageNum/pageSize/pages、kw、flash（一次性提示）
    session 作用域：保存后的提示 flash 由控制器读取后放入 request 并立即从 session 清除
    application 作用域：postTotal（全站累计发帖）、postViewCount（本页被访问次数）
--%>
<c:set var="title" value="社区分享（JSP 示例）" scope="request"/>
<jsp:include page="/WEB-INF/views/common/head.jsp"/>
<main class="sz-main">
    <div class="sz-page">
        <h4 class="mb-3">我的分享（JSP 动态列表）</h4>

        <%-- application 作用域示例：全体用户共享，应用重启后清零 --%>
        <div class="alert alert-info py-2">
            本站累计发帖 <b><c:out value="${applicationScope.postTotal}"/></b> 篇，
            本页已被访问 <b><c:out value="${applicationScope.postViewCount}"/></b> 次
            <span class="text-muted">（application 作用域示例，全体用户共享）</span>
        </div>

        <%-- session 作用域传递的一次性提示，控制器读取后已从 session 中清除 --%>
        <c:if test="${not empty flash}">
            <div class="alert ${flashError ? 'alert-danger' : 'alert-success'} py-2">
                <c:out value="${flash}"/>
            </div>
        </c:if>

        <%-- 关键词查询：GET 表单提交到本页 --%>
        <form class="row g-2 mb-3" method="get" action="${pageContext.request.contextPath}/pages/community/jsp-list">
            <div class="col-auto">
                <input type="text" class="form-control" name="kw" value="<c:out value="${kw}"/>" placeholder="按标题或正文查询">
            </div>
            <div class="col-auto">
                <select class="form-select" name="category">
                    <option value="">全部分类</option>
                    <c:forEach var="e" items="${categoryNames}">
                        <option value="<c:out value="${e.key}"/>" ${e.key == category ? 'selected' : ''}><c:out value="${e.value}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div class="col-auto">
                <button type="submit" class="btn btn-success">查询</button>
            </div>
            <div class="col-auto">
                <a class="btn btn-outline-success" href="${pageContext.request.contextPath}/pages/community/jsp-edit">发布分享</a>
            </div>
        </form>

        <c:set var="ctx" value="${pageContext.request.contextPath}"/>
        <p class="text-muted">共 <c:out value="${total}"/> 条，第 <c:out value="${pageNum}"/> / <c:out value="${pages}"/> 页</p>

        <c:choose>
            <c:when test="${empty posts}">
                <div class="text-center text-muted py-5">暂无数据</div>
            </c:when>
            <c:otherwise>
                <div class="table-responsive">
                    <table class="table table-hover align-middle">
                        <thead>
                        <tr>
                            <th>编号</th><th>标题</th><th>分类</th><th>状态</th>
                            <th>点赞</th><th>评论</th><th>创建时间</th><th>操作</th>
                        </tr>
                        </thead>
                        <tbody>
                        <%-- c:forEach 遍历 request 作用域中的列表，varStatus 取得行号 --%>
                        <c:forEach var="p" items="${posts}" varStatus="st">
                            <tr>
                                <td><c:out value="${st.index + 1 + (pageNum - 1) * pageSize}"/></td>
                                <td>
                                    <c:out value="${p.title}"/>
                                    <c:if test="${p.has_pending == 1}">
                                        <span class="badge text-bg-warning">修改待审核</span>
                                    </c:if>
                                </td>
                                <td><c:out value="${categoryNames[p.category]}"/></td>
                                <c:choose>
                                    <c:when test="${p.status == 'REJECTED'}">
                                        <td><span class="badge text-bg-danger">退回修改</span>
                                            <small class="text-muted d-block"><c:out value="${p.review_opinion}"/></small></td>
                                    </c:when>
                                    <c:otherwise>
                                        <td><c:out value="${statusNames[p.status]}"/></td>
                                    </c:otherwise>
                                </c:choose>
                                <td><c:out value="${p.like_count}"/></td>
                                <td><c:out value="${p.comment_count}"/></td>
                                <td><c:out value="${p.created_at}"/></td>
                                <td class="text-nowrap">
                                    <%-- c:url 自动编码参数 --%>
                                    <a class="btn btn-sm btn-outline-primary" href="<c:url value="/pages/community/jsp-edit"><c:param name="id" value="${p.id}"/></c:url>">编辑</a>
                                    <a class="btn btn-sm btn-outline-secondary" href="<c:url value="/pages/community/detail"><c:param name="id" value="${p.id}"/></c:url>">查看</a>
                                </td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                </div>
            </c:otherwise>
        </c:choose>

        <%-- 分页：上一页 / 下一页，保留查询条件 --%>
        <nav>
            <ul class="pagination">
                <li class="page-item ${pageNum <= 1 ? 'disabled' : ''}">
                    <a class="page-link" href="<c:url value="/pages/community/jsp-list">
                        <c:param name="pageNum" value="${pageNum - 1}"/>
                        <c:param name="pageSize" value="${pageSize}"/>
                        <c:param name="kw" value="${kw}"/>
                        <c:param name="category" value="${category}"/>
                    </c:url>">上一页</a>
                </li>
                <li class="page-item disabled"><span class="page-link">第 <c:out value="${pageNum}"/> 页</span></li>
                <li class="page-item ${pageNum >= pages ? 'disabled' : ''}">
                    <a class="page-link" href="<c:url value="/pages/community/jsp-list">
                        <c:param name="pageNum" value="${pageNum + 1}"/>
                        <c:param name="pageSize" value="${pageSize}"/>
                        <c:param name="kw" value="${kw}"/>
                        <c:param name="category" value="${category}"/>
                    </c:url>">下一页</a>
                </li>
            </ul>
        </nav>
    </div>
</main>
<jsp:include page="/WEB-INF/views/common/scripts.jsp"/>
</body>
</html>
