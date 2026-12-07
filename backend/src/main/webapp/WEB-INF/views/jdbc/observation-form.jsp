<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  JDBC 观察记录练习·编辑页。表单数据 post 为 JavaBean（JdbcObservation），
  提交到 /jdbc/observations/save，由 Servlet 逐项读取参数并校验；校验失败时回到本页并回显。
--%>
<jsp:include page="/WEB-INF/views/common/head.jsp"/>
<main class="sz-main">
    <div class="sz-page" style="max-width:760px">
        <h5 class="sz-title mb-3"><c:out value="${empty post.id ? '新增观察记录' : '编辑观察记录'}"/></h5>

        <c:if test="${not empty errors}">
            <div class="alert alert-danger">
                <ul class="mb-0">
                    <c:forEach var="e" items="${errors}"><li><c:out value="${e}"/></li></c:forEach>
                </ul>
            </div>
        </c:if>

        <form method="post" action="${ctx}/jdbc/observations/save">
            <input type="hidden" name="id" value="<c:out value='${post.id}'/>">
            <div class="row g-3">
                <div class="col-md-6">
                    <label class="form-label">物种</label>
                    <select class="form-select" name="speciesId">
                        <option value="">待鉴定</option>
                        <c:forEach var="s" items="${speciesOptions}">
                            <option value="${s.id}" ${post.speciesId == s.id ? 'selected' : ''}><c:out value="${s.name}"/></option>
                        </c:forEach>
                    </select>
                </div>
                <div class="col-md-6">
                    <label class="form-label required">观察日期</label>
                    <input class="form-control" type="date" name="observeDate" required value="<c:out value='${post.observeDate}'/>">
                </div>
                <div class="col-md-4">
                    <label class="form-label">生境</label>
                    <input class="form-control" name="habitat" maxlength="64" value="<c:out value='${post.habitat}'/>" placeholder="如：针阔混交林">
                </div>
                <div class="col-md-4">
                    <label class="form-label required">数量</label>
                    <input class="form-control" type="number" name="quantity" min="1" max="99999" required value="<c:out value='${post.quantity}'/>">
                </div>
                <div class="col-md-4">
                    <label class="form-label">状态</label>
                    <select class="form-select" name="status">
                        <c:forEach var="st" items="${statusLabels}">
                            <c:if test="${st.key != 'NEED_FIX'}">
                                <option value="${st.key}" ${post.status == st.key ? 'selected' : ''}><c:out value="${st.value}"/></option>
                            </c:if>
                        </c:forEach>
                    </select>
                </div>
                <div class="col-12">
                    <label class="form-label">行为</label>
                    <input class="form-control" name="behavior" maxlength="255" value="<c:out value='${post.behavior}'/>">
                </div>
                <div class="col-12">
                    <label class="form-label">说明</label>
                    <textarea class="form-control" name="description" rows="3" maxlength="1000"><c:out value="${post.description}"/></textarea>
                </div>
            </div>
            <div class="mt-3 d-flex gap-2">
                <button class="btn btn-success" type="submit">保存</button>
                <a class="btn btn-outline-secondary" href="${ctx}/jdbc/observations">取消</a>
            </div>
        </form>
    </div>
</main>
<jsp:include page="/WEB-INF/views/common/scripts.jsp"/>
</body>
</html>
