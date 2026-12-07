package com.senzhi.common.web;

import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;

/**
 * 保存当前 Spring 容器引用，供 web.xml 里声明的普通 Servlet 使用。
 *
 * 本工程没有配置 ContextLoaderListener，唯一的容器是 DispatcherServlet 自己创建的子容器，
 * 所以 ServletContext 中没有“根容器”属性，
 * WebApplicationContextUtils.getWebApplicationContext(...) 会返回 null。
 * JDBC 练习 Servlet 这类非 Spring 管理的组件通过本类取 bean。
 */
@Component
public class SpringContext implements ApplicationContextAware {

    private static ApplicationContext context;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        context = applicationContext;
    }

    /** 容器未初始化时返回 null */
    public static ApplicationContext get() {
        return context;
    }
}