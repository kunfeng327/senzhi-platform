<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%--
  平台首页：由 PageController 把 portal（统计、推荐物种、最新分享、公告、公开问答、公开观察记录）
  放入 request 作用域，本页用 JSTL 渲染。游客与登录用户看到的内容相同，入口按角色显示。
--%>
<c:set var="title" value="平台首页" scope="request"/>
<jsp:include page="/WEB-INF/views/common/head.jsp"/>
<main class="sz-main no-side">
    <div class="sz-hero-banner mb-3">
        <div>
            <h2>认识身边的野生动植物</h2>
            <p>识图知音 · 物种图鉴 · 专家复核 · 野外调查 · 知识分享</p>
            <c:choose>
                <c:when test="${not empty loginUser}">
                    <span class="text-light small">您好，<c:out value="${loginUser.displayName}"/>，欢迎回来</span>
                </c:when>
                <c:otherwise>
                    <a class="btn btn-light btn-sm mt-2" href="${ctx}/login.jsp">登录 / 注册</a>
                </c:otherwise>
            </c:choose>
        </div>
        <div class="sz-stat-cards flex-grow-1">
            <div class="sz-stat"><div class="v"><c:out value="${portal.stats.species_count}"/></div><div class="t">收录物种</div></div>
            <div class="sz-stat"><div class="v"><c:out value="${portal.stats.sample_count}"/></div><div class="t">图像 / 声音样本</div></div>
            <div class="sz-stat"><div class="v"><c:out value="${portal.stats.observation_count}"/></div><div class="t">已复核观察记录</div></div>
            <div class="sz-stat"><div class="v"><c:out value="${portal.stats.post_count}"/></div><div class="t">社区分享</div></div>
            <div class="sz-stat"><div class="v"><c:out value="${portal.stats.user_count}"/></div><div class="t">注册用户</div></div>
        </div>
    </div>

    <div class="sz-entries mb-3">
        <a class="sz-entry" href="${ctx}/pages/species/index"><h4>物种图鉴</h4><p>分类树浏览物种档案、样本与知识关系</p></a>
        <c:choose>
            <c:when test="${not empty loginUser}">
                <a class="sz-entry" href="${ctx}/pages/identify/index"><h4>识图 · 知音</h4><p>上传照片或录音，获取候选物种（模拟结果）</p></a>
            </c:when>
            <c:otherwise>
                <a class="sz-entry" href="${ctx}/pages/community/index"><h4>社区交流</h4><p>观察笔记、科普分享与鉴定求助</p></a>
            </c:otherwise>
        </c:choose>
        <a class="sz-entry" href="${ctx}/pages/expert/index"><h4>专家问答</h4><p>向专家提问，查看已公开的答复</p></a>
        <a class="sz-entry" href="${ctx}/pages/qa/index"><h4>知道问答</h4><p>平台知识智能问答（模拟模式）</p></a>
    </div>

    <div class="row g-3">
        <div class="col-lg-8">
            <div class="sz-panel mb-3">
                <h6 class="sz-card-title">推荐物种</h6>
                <div class="sz-species-grid">
                    <c:forEach var="s" items="${portal.species}">
                        <a class="sz-species-card" href="${ctx}/pages/species/index?id=${s.id}">
                            <img src="${empty s.image_url ? ctx.concat('/static/img/species-placeholder.svg') : s.image_url}" alt="<c:out value="${s.name}"/>">
                            <div class="name"><c:out value="${s.name}"/></div>
                            <div class="sci"><c:out value="${s.scientific_name}"/></div>
                        </a>
                    </c:forEach>
                </div>
                <c:if test="${empty portal.species}">
                    <div class="text-muted">暂无数据</div>
                </c:if>
            </div>

            <div class="sz-panel mb-3">
                <h6 class="sz-card-title">最新公开观察记录</h6>
                <ul class="sz-list-plain">
                    <c:forEach var="o" items="${portal.observations}">
                        <li>
                            <b><c:out value="${o.species_name}"/></b>
                            <span class="text-muted">· <c:out value="${fn:substring(o.observe_date,0,10)}"/> · <c:out value="${empty o.region ? '位置未公开' : o.region}"/> · 数量 <c:out value="${o.quantity}"/></span>
                            <c:if test="${not empty o.behavior}"><div class="meta">行为：<c:out value="${o.behavior}"/></div></c:if>
                        </li>
                    </c:forEach>
                </ul>
                <c:if test="${empty portal.observations}">
                    <div class="text-muted">暂无数据</div>
                </c:if>
                <div class="small text-muted mt-2">公开记录只显示行政区，精确位置仅对有权限的用户开放。</div>
            </div>

            <div class="sz-panel">
                <h6 class="sz-card-title">社区最新分享</h6>
                <ul class="sz-list-plain">
                    <c:forEach var="p" items="${portal.posts}">
                        <li>
                            <a href="${ctx}/pages/community/detail?id=${p.id}"><c:out value="${p.title}"/></a>
                            <div class="meta">
                                <c:choose>
                                    <c:when test="${p.category == 'NOTE'}">观察笔记</c:when>
                                    <c:when test="${p.category == 'SCIENCE'}">科普分享</c:when>
                                    <c:otherwise>求鉴定</c:otherwise>
                                </c:choose>
                                · <c:out value="${empty p.real_name ? '匿名用户' : p.real_name}"/>
                                · <c:out value="${fn:substring(fn:replace(p.published_at,'T',' '),0,16)}"/>
                            </div>
                        </li>
                    </c:forEach>
                </ul>
                <c:if test="${empty portal.posts}">
                    <div class="text-muted">暂无数据</div>
                </c:if>
            </div>
        </div>

        <div class="col-lg-4">
            <div class="sz-panel mb-3">
                <h6 class="sz-card-title">平台公告</h6>
                <c:forEach var="a" items="${portal.announcements}">
                    <div class="mb-2 pb-2 border-bottom">
                        <b><c:out value="${a.title}"/></b>
                        <div class="small text-muted"><c:out value="${fn:substring(a.published_at,0,10)}"/></div>
                        <div class="small text-truncate-2"><c:out value="${a.content}"/></div>
                    </div>
                </c:forEach>
                <c:if test="${empty portal.announcements}">
                    <div class="text-muted">暂无数据</div>
                </c:if>
            </div>

            <div class="sz-panel">
                <h6 class="sz-card-title">已公开的专家问答</h6>
                <ul class="sz-list-plain">
                    <c:forEach var="q" items="${portal.questions}">
                        <li>
                            <a href="${ctx}/pages/expert/question?id=${q.id}"><c:out value="${q.title}"/></a>
                            <div class="meta">
                                <c:out value="${empty q.direction ? '综合' : q.direction}"/>
                                · <c:out value="${empty q.real_name ? '匿名用户' : q.real_name}"/>
                            </div>
                        </li>
                    </c:forEach>
                </ul>
                <c:if test="${empty portal.questions}">
                    <div class="text-muted">暂无数据</div>
                </c:if>
                <a class="small" href="${ctx}/pages/expert/index">查看更多 →</a>
            </div>
        </div>
    </div>
</main>
<jsp:include page="/WEB-INF/views/common/scripts.jsp"/>
</body>
</html>
