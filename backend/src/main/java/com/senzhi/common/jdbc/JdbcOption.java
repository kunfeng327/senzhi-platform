package com.senzhi.common.jdbc;

/** JDBC 练习页的下拉选项 JavaBean */
public class JdbcOption {

    private Long id;
    private String name;

    public JdbcOption() {
    }

    public JdbcOption(Long id, String name) {
        this.id = id;
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
