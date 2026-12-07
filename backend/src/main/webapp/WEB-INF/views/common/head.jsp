<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%-- 公共页头：JSP 动态包含，request 作用域中的 loginUser 由鉴权拦截器写入 --%>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="current" value="${pageContext.request.requestURI.substring(pageContext.request.contextPath.length())}" scope="request"/>
<jsp:useBean id="menus" class="com.senzhi.common.web.Menus" scope="request"/>
<jsp:setProperty name="menus" property="user" value="${loginUser}"/>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><c:out value="${empty title ? '森知平台' : title}"/> · 森知野生动植物识别与知识服务平台</title>
    <link rel="stylesheet" href="${ctx}/static/vendor/bootstrap/bootstrap.min.css">
    <link rel="stylesheet" href="${ctx}/static/vendor/leaflet/leaflet.css">
    <link rel="stylesheet" href="${ctx}/static/css/sz.css?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>">
</head>
<body data-ctx="${ctx}">
<jsp:include page="navbar.jsp"/>
<c:if test="${noSidebar != true}">
    <jsp:include page="sidebar.jsp"/>
</c:if>
