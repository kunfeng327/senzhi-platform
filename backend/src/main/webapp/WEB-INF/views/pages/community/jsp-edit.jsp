<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  JSP 编辑页示例：数据来自 request 作用域中的 JavaBean post（com.senzhi.community.entity.Post），
  表单提交到 POST /pages/community/jsp-save，由控制器把字段绑定到 Post 对象后保存。
--%>
<c:set var="title" value="分享编辑（JSP 示例）" scope="request"/>
<jsp:include page="/WEB-INF/views/common/head.jsp"/>
<main class="sz-main">
    <div class="sz-page">
        <h4 class="mb-3">${empty post.id ? '发布分享' : '编辑分享'}（JSP 示例）</h4>

        <c:if test="${not empty post.id}">
            <div class="mb-3 text-muted">
                当前状态：<c:out value="${post.status eq 'PUBLISHED' ? '已发布' : (post.status eq 'PENDING' ? '待审核' : (post.status eq 'REJECTED' ? '退回修改' : (post.status eq 'OFFLINE' ? '已下架' : '草稿')))}"/>
                <c:if test="${not empty post.reviewOpinion}">
                    ，审核意见：<c:out value="${post.reviewOpinion}"/>
                </c:if>
                <c:if test="${post.hasPending == 1}">
                    ，您提交的修改正在等待管理员审核
                </c:if>
            </div>
            <c:if test="${post.status eq 'PUBLISHED'}">
                <div class="alert alert-warning py-2">
                    已公开的内容修改后不会直接替换，新内容须经管理员审核通过后才会公开。
                </div>
            </c:if>
            <c:if test="${post.status eq 'PENDING'}">
                <div class="alert alert-secondary py-2">审核中的分享暂不能修改，请等待审核结果。</div>
            </c:if>
        </c:if>

        <form method="post" action="${pageContext.request.contextPath}/pages/community/jsp-save" class="col-lg-8" ${post.status eq 'PENDING' ? 'onsubmit="return false"' : ''}>
            <c:if test="${not empty post.id}">
                <input type="hidden" name="id" value="<c:out value="${post.id}"/>">
            </c:if>
            <div class="mb-3">
                <label class="form-label">标题 <span class="text-danger">*</span></label>
                <%-- 文本一律用 c:out 输出，防止脚本注入 --%>
                <input type="text" class="form-control" name="title" maxlength="128" required
                       value="<c:out value='${post.title}'/>">
            </div>
            <div class="mb-3">
                <label class="form-label">分类 <span class="text-danger">*</span></label>
                <select class="form-select" name="category" required>
                    <c:forEach var="e" items="${categoryNames}">
                        <option value="<c:out value="${e.key}"/>" ${e.key eq post.category ? 'selected' : ''}>
                            <c:out value="${e.value}"/>
                        </option>
                    </c:forEach>
                </select>
            </div>
            <div class="mb-3">
                <label class="form-label">正文 <span class="text-danger">*</span></label>
                <textarea class="form-control" name="content" rows="10" required><c:out value='${post.content}'/></textarea>
            </div>
            <c:choose>
                <c:when test="${empty post.id}">
                    <button type="submit" name="asDraft" value="1" class="btn btn-outline-secondary">存为草稿</button>
                    <button type="submit" name="asDraft" value="0" class="btn btn-success">提交审核</button>
                </c:when>
                <c:otherwise>
                    <button type="submit" class="btn btn-success" ${post.status eq 'PENDING' ? 'disabled' : ''}>保存</button>
                </c:otherwise>
            </c:choose>
            <a class="btn btn-outline-secondary" href="${pageContext.request.contextPath}/pages/community/jsp-list">返回列表</a>
        </form>
    </div>
</main>
<jsp:include page="/WEB-INF/views/common/scripts.jsp"/>
</body>
</html>
