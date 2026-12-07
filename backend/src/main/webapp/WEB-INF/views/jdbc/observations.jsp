<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  JDBC 观察记录练习·列表页。数据由 JdbcObservationServlet 以原生 JDBC 查询后放入 request 作用域。
  作用域示例：
    request     posts / total / pageNum（本次请求有效）
    session     flash（重定向后只显示一次的提示，显示后即清除）
    application jdbcVisitCount（所有用户共享的练习页访问次数）
--%>
<jsp:include page="/WEB-INF/views/common/head.jsp"/>
<main class="sz-main">
    <div class="sz-page">
        <div class="alert alert-light border small mb-3">
            本页为课程练习：<b>JdbcObservationServlet</b>（手写 Servlet）+ <b>JdbcObservationDao</b>（Connection / PreparedStatement / ResultSet）
            + JavaBean <b>JdbcObservation</b> + JSTL。列表数据在 <b>request</b> 作用域，操作提示在 <b>session</b> 作用域，
            访问次数在 <b>application</b> 作用域（当前值：<c:out value="${applicationScope.jdbcVisitCount}"/>）。
        </div>

        <c:if test="${not empty denyMessage}">
            <div class="alert alert-warning"><c:out value="${denyMessage}"/></div>
        </c:if>
        <c:if test="${not empty flash}">
            <%-- 一次性提示：读取后立即从 session 中移除，刷新页面不再出现 --%>
            <div class="alert alert-success"><c:out value="${flash}"/></div>
            <% session.removeAttribute("jdbcFlash"); %>
        </c:if>

        <c:if test="${empty denyMessage}">
            <div class="sz-toolbar">
                <div class="sz-toolbar-left">
                    <h5 class="sz-title">观察记录</h5>
                    <form class="d-flex gap-2" method="get" action="${ctx}/jdbc/observations">
                        <input class="form-control form-control-sm sz-kw" type="search" name="kw"
                               placeholder="编号 / 物种 / 暂定名" value="<c:out value='${kw}'/>">
                        <button class="btn btn-sm btn-success" type="submit">查询</button>
                        <a class="btn btn-sm btn-outline-secondary" href="${ctx}/jdbc/observations">重置</a>
                    </form>
                </div>
                <div class="sz-toolbar-right">
                    <c:choose>
                        <c:when test="${canEdit}">
                            <a class="btn btn-sm btn-success" href="${ctx}/jdbc/observations/edit">新增观察记录</a>
                        </c:when>
                        <c:otherwise>
                            <button class="btn btn-sm btn-success" type="button" disabled title="仅系统管理员可新增、修改、删除">新增观察记录</button>
                        </c:otherwise>
                    </c:choose>
                </div>
            </div>

            <div class="table-responsive">
                <table class="table table-hover sz-table align-middle">
                    <thead>
                    <tr>
                        <th>编号</th>
                        <th>物种</th>
                        <th>观察日期</th>
                        <th>生境</th>
                        <th class="text-end">数量</th>
                        <th>位置来源</th>
                        <th>状态</th>
                        <th>记录人</th>
                        <th>操作</th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="o" items="${posts}">
                        <tr>
                            <td><c:out value="${o.observeNo}"/></td>
                            <td><c:out value="${empty o.speciesName ? '待鉴定' : o.speciesName}"/></td>
                            <td><c:out value="${o.observeDate}"/></td>
                            <td><c:out value="${o.habitat}"/></td>
                            <td class="text-end"><c:out value="${o.quantity}"/></td>
                            <td><c:out value="${o.locationSource}"/></td>
                            <td><c:out value="${statusLabels[o.status]}"/></td>
                            <td><c:out value="${o.realName}"/></td>
                            <td class="sz-ops">
                                <c:choose>
                                    <c:when test="${canEdit}">
                                        <a class="btn btn-sm btn-outline-success sz-op"
                                           href="${ctx}/jdbc/observations/edit?id=${o.id}">编辑</a>
                                        <form class="d-inline" method="post" action="${ctx}/jdbc/observations/delete"
                                              onsubmit="return confirm('确定删除该条观察记录吗？');">
                                            <input type="hidden" name="id" value="${o.id}">
                                            <button class="btn btn-sm btn-outline-danger sz-op" type="submit">删除</button>
                                        </form>
                                    </c:when>
                                    <c:otherwise>
                                        <span class="text-muted small">仅可查看</span>
                                    </c:otherwise>
                                </c:choose>
                            </td>
                        </tr>
                    </c:forEach>
                    <c:if test="${empty posts}">
                        <tr>
                            <td colspan="9" class="text-center text-muted py-4">暂无数据</td>
                        </tr>
                    </c:if>
                    </tbody>
                </table>
            </div>

            <div class="sz-list-foot">
                <div>共 <b><c:out value="${total}"/></b> 条，第 <b><c:out value="${pageNum}"/></b> / <c:out value="${pages}"/> 页</div>
                <ul class="pagination pagination-sm mb-0">
                    <li class="page-item ${pageNum <= 1 ? 'disabled' : ''}">
                        <a class="page-link" href="${ctx}/jdbc/observations?kw=<c:out value='${kw}'/>&amp;pageNum=${pageNum - 1}">上一页</a>
                    </li>
                    <li class="page-item ${pageNum >= pages ? 'disabled' : ''}">
                        <a class="page-link" href="${ctx}/jdbc/observations?kw=<c:out value='${kw}'/>&amp;pageNum=${pageNum + 1}">下一页</a>
                    </li>
                </ul>
            </div>
        </c:if>
    </div>
</main>
<jsp:include page="/WEB-INF/views/common/scripts.jsp"/>
</body>
</html>
