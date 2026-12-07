package com.senzhi.common.controller;

import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.response.ApiResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GuestAllowed
    @GetMapping("/health")
    public ApiResponse<Map<String, String>> health() {
        return ApiResponse.success(Map.of(
                "application", "Senzhi",
                "status", "UP",
                "framework", "Spring MVC"));
    }

    /** MyBatis 与 MySQL 连通性检查 */
    @GuestAllowed
    @GetMapping("/health/db")
    public ApiResponse<Map<String, Object>> db() {
        Long users = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user", Long.class);
        return ApiResponse.success(Map.of("database", "UP", "users", users));
    }
}
