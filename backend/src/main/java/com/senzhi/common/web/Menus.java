package com.senzhi.common.web;

import com.senzhi.common.auth.LoginUser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 左侧功能树菜单（在 JSP 中以 JavaBean 方式使用）。
 * 页面按角色显示入口：游客只看公开入口，超级管理员可进入全部模块。
 */
public class Menus {

    /** 菜单项 */
    public static class Item {
        private final String title;
        private final String path;
        private final String roles;
        private final boolean publicView;

        Item(String title, String path, String roles, boolean publicView) {
            this.title = title;
            this.path = path;
            this.roles = roles;
            this.publicView = publicView;
        }

        public String getTitle() {
            return title;
        }

        public String getPath() {
            return path;
        }

        public String getRoles() {
            return roles;
        }

        public boolean isPublicView() {
            return publicView;
        }
    }

    /** 菜单分组 */
    public static class Group {
        private final String title;
        private final List<Item> items = new ArrayList<>();

        Group(String title) {
            this.title = title;
        }

        Group add(String title, String path) {
            items.add(new Item(title, path, "", false));
            return this;
        }

        Group add(String title, String path, String roles) {
            items.add(new Item(title, path, roles, false));
            return this;
        }

        Group addPublic(String title, String path) {
            items.add(new Item(title, path, "", true));
            return this;
        }

        public String getTitle() {
            return title;
        }

        public List<Item> getItems() {
            return items;
        }
    }

    private static final List<Group> ALL = new ArrayList<>();
    private static final Map<String, String> TITLES = new LinkedHashMap<>();

    static {
        ALL.add(new Group("门户")
                .addPublic("平台首页", "/pages/home/index")
                .add("个人空间", "/pages/home/mine")
                .add("站内通知", "/pages/expert/notifications"));
        ALL.add(new Group("识图 · 知音")
                .add("识图识别", "/pages/identify/index")
                .add("观察记录", "/pages/identify/observations"));
        ALL.add(new Group("知识")
                .addPublic("物种图鉴", "/pages/species/index")
                .addPublic("样本库", "/pages/species/samples")
                .add("我的收藏", "/pages/species/favorites")
                .add("知识维护", "/pages/species/admin", "SUPER_ADMIN,ADMIN"));
        ALL.add(new Group("知道")
                .add("智能问答", "/pages/qa/index"));
        ALL.add(new Group("社区交流")
                .addPublic("社区交流", "/pages/community/index")
                .add("我的分享", "/pages/community/mine")
                .add("内容审核", "/pages/community/review", "SUPER_ADMIN,ADMIN"));
        ALL.add(new Group("专家服务")
                .addPublic("专家问答", "/pages/expert/index")
                .add("我的提问", "/pages/expert/mine")
                .add("专家工作台", "/pages/expert/questions", "SUPER_ADMIN,ADMIN,EXPERT")
                .add("专家申请", "/pages/expert/apply")
                .add("个人资料", "/pages/auth/profile"));
        ALL.add(new Group("野外作业")
                .add("单位与项目", "/pages/area/orgs", "SUPER_ADMIN,ADMIN,ORG_MANAGER")
                .add("作业区", "/pages/area/areas")
                .add("调查任务", "/pages/task/index")
                .add("我的任务", "/pages/task/my")
                .add("成果验收", "/pages/task/acceptance", "SUPER_ADMIN,ADMIN,ORG_MANAGER"));
        ALL.add(new Group("统计分析")
                .add("数据概览", "/pages/statistics/overview"));
        ALL.add(new Group("系统管理")
                .add("账号与权限", "/pages/auth/users", "SUPER_ADMIN,ADMIN,ORG_MANAGER")
                .add("操作日志", "/pages/auth/logs", "SUPER_ADMIN,ADMIN")
                .add("文件管理", "/pages/auth/files"));
        ALL.add(new Group("课程练习")
                .add("JDBC 观察记录练习", "/jdbc/observations"));
        for (Group g : ALL) {
            for (Item item : g.items) {
                TITLES.put(item.path, item.title);
            }
        }
    }

    private LoginUser user;

    public Menus() {
    }

    public LoginUser getUser() {
        return user;
    }

    public void setUser(LoginUser user) {
        this.user = user;
    }

    /** 当前用户可见的菜单分组 */
    public List<Group> getGroups() {
        List<Group> out = new ArrayList<>();
        for (Group g : ALL) {
            Group visible = new Group(g.title);
            for (Item item : g.items) {
                if (visible(item)) {
                    visible.items.add(item);
                }
            }
            if (!visible.items.isEmpty()) {
                out.add(visible);
            }
        }
        return out;
    }

    private boolean visible(Item item) {
        if (user == null) {
            return item.publicView;
        }
        if (item.roles == null || item.roles.isEmpty()) {
            return true;
        }
        for (String role : item.roles.split(",")) {
            if (user.hasRole(role.trim())) {
                return true;
            }
        }
        return false;
    }

    public boolean isGuest() {
        return user == null;
    }

    public String getDisplayName() {
        return user == null ? "" : user.getDisplayName();
    }

    public String getHome() {
        return user == null ? "/pages/home/index" : user.getHome();
    }

    /** 页面标题 */
    public static String titleOf(String path) {
        return TITLES.getOrDefault(path, "森知平台");
    }
}
