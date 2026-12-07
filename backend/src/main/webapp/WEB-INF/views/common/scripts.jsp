<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<script>
    // 当前登录用户（游客为 null），页面脚本通过 SZ.me() 读取
    window.SZ_USER = ${empty meJson ? 'null' : meJson};
</script>
<script src="${ctx}/static/vendor/bootstrap/bootstrap.bundle.min.js"></script>
<script src="${ctx}/static/vendor/leaflet/leaflet.js"></script>
<script src="${ctx}/static/vendor/echarts/echarts.min.js"></script>
<script src="${ctx}/static/js/sz-core.js?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>"></script>
<script src="${ctx}/static/js/sz-map.js?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>"></script>
<script src="${ctx}/static/js/sz-list.js?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>"></script>
<script src="${ctx}/static/js/sz-common.js?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>"></script>
