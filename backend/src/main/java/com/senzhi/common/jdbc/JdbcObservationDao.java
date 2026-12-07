package com.senzhi.common.jdbc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * JDBC 基础练习：不使用 MyBatis，手写 Connection、PreparedStatement、ResultSet 访问 observation 表。
 * 所有含用户输入的 SQL 都使用占位符传参，防止 SQL 注入；连接在 finally 中关闭。
 * 连接来自 spring-database.xml 配置的 DataSource（地址、账号、口令与环境变量规则与其余模块一致）。
 */
public class JdbcObservationDao {

    /** 与主流程 Nos 生成器一致：OB + yyMMddHHmmssSSS */
    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyMMddHHmmssSSS");

    private final DataSource dataSource;

    public JdbcObservationDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 分页查询：admin 为 true 时查看全部记录，否则只看本人记录（user_id = userId） */
    public List<JdbcObservation> page(Long userId, boolean admin, String kw, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT o.id, o.observe_no, o.species_id, s.name AS species_name, u.real_name, "
                        + "o.observe_date, o.habitat, o.quantity, o.behavior, o.description, "
                        + "o.longitude, o.latitude, o.location_source, o.status, o.created_at "
                        + "FROM observation o "
                        + "LEFT JOIN species s ON s.id = o.species_id "
                        + "LEFT JOIN user u ON u.id = o.user_id "
                        + "WHERE o.is_deleted = 0");
        if (!admin) {
            sql.append(" AND o.user_id = ?");
        }
        if (kw != null && !kw.isBlank()) {
            sql.append(" AND (o.observe_no LIKE ? OR s.name LIKE ? OR o.tentative_name LIKE ?)");
        }
        sql.append(" ORDER BY o.id DESC LIMIT ?, ?");
        List<JdbcObservation> list = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = 1;
            if (!admin) {
                ps.setLong(i++, userId);
            }
            if (kw != null && !kw.isBlank()) {
                ps.setString(i++, "%" + kw + "%");
                ps.setString(i++, "%" + kw + "%");
                ps.setString(i++, "%" + kw + "%");
            }
            ps.setInt(i++, offset);
            ps.setInt(i, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("观察记录查询失败", e);
        }
        return list;
    }

    /** 统计条数，条件与 page 一致 */
    public long count(Long userId, boolean admin, String kw) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM observation o "
                        + "LEFT JOIN species s ON s.id = o.species_id "
                        + "WHERE o.is_deleted = 0");
        if (!admin) {
            sql.append(" AND o.user_id = ?");
        }
        if (kw != null && !kw.isBlank()) {
            sql.append(" AND (o.observe_no LIKE ? OR s.name LIKE ? OR o.tentative_name LIKE ?)");
        }
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = 1;
            if (!admin) {
                ps.setLong(i++, userId);
            }
            if (kw != null && !kw.isBlank()) {
                ps.setString(i++, "%" + kw + "%");
                ps.setString(i++, "%" + kw + "%");
                ps.setString(i++, "%" + kw + "%");
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("观察记录统计失败", e);
        }
    }

    public JdbcObservation findById(Long id) {
        String sql = "SELECT o.id, o.observe_no, o.species_id, s.name AS species_name, u.real_name, "
                + "o.observe_date, o.habitat, o.quantity, o.behavior, o.description, "
                + "o.longitude, o.latitude, o.location_source, o.status, o.created_at "
                + "FROM observation o "
                + "LEFT JOIN species s ON s.id = o.species_id "
                + "LEFT JOIN user u ON u.id = o.user_id "
                + "WHERE o.id = ? AND o.is_deleted = 0";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("观察记录查询失败", e);
        }
    }

    /** 新增记录：编号、记录人、位置来源由服务端给定；返回自增主键 */
    public long insert(JdbcObservation o, Long userId) {
        String sql = "INSERT INTO observation (observe_no, user_id, species_id, observe_date, habitat, "
                + "quantity, behavior, description, location_source, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "OB" + LocalDateTime.now().format(NO_FORMAT));
            ps.setLong(2, userId);
            if (o.getSpeciesId() == null) {
                ps.setNull(3, java.sql.Types.BIGINT);
            } else {
                ps.setLong(3, o.getSpeciesId());
            }
            ps.setDate(4, java.sql.Date.valueOf(o.getObserveDate()));
            ps.setString(5, o.getHabitat());
            ps.setInt(6, o.getQuantity());
            ps.setString(7, o.getBehavior());
            ps.setString(8, o.getDescription());
            ps.setString(9, "MANUAL");
            ps.setString(10, o.getStatus());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("观察记录新增失败", e);
        }
    }

    /** 修改记录：只更新练习页允许维护的字段 */
    public int update(JdbcObservation o) {
        String sql = "UPDATE observation SET species_id = ?, observe_date = ?, habitat = ?, quantity = ?, "
                + "behavior = ?, description = ?, status = ? WHERE id = ? AND is_deleted = 0";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (o.getSpeciesId() == null) {
                ps.setNull(1, java.sql.Types.BIGINT);
            } else {
                ps.setLong(1, o.getSpeciesId());
            }
            ps.setDate(2, java.sql.Date.valueOf(o.getObserveDate()));
            ps.setString(3, o.getHabitat());
            ps.setInt(4, o.getQuantity());
            ps.setString(5, o.getBehavior());
            ps.setString(6, o.getDescription());
            ps.setString(7, o.getStatus());
            ps.setLong(8, o.getId());
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("观察记录修改失败", e);
        }
    }

    /** 逻辑删除 */
    public int delete(Long id) {
        String sql = "UPDATE observation SET is_deleted = 1 WHERE id = ? AND is_deleted = 0";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("观察记录删除失败", e);
        }
    }

    /** 物种下拉：只取已发布的物种 */
    public List<JdbcOption> speciesOptions() {
        String sql = "SELECT id, name FROM species WHERE status = 'PUBLISHED' AND is_deleted = 0 ORDER BY id";
        List<JdbcOption> list = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new JdbcOption(rs.getLong(1), rs.getString(2)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("物种列表查询失败", e);
        }
        return list;
    }

    /** 物种数：用于页面上的 application 作用域统计示例 */
    public long countSpecies() {
        String sql = "SELECT COUNT(*) FROM species WHERE is_deleted = 0";
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("物种统计失败", e);
        }
    }

    private JdbcObservation mapRow(ResultSet rs) throws SQLException {
        JdbcObservation o = new JdbcObservation();
        o.setId(rs.getLong("id"));
        o.setObserveNo(rs.getString("observe_no"));
        long speciesId = rs.getLong("species_id");
        o.setSpeciesId(rs.wasNull() ? null : speciesId);
        o.setSpeciesName(rs.getString("species_name"));
        o.setRealName(rs.getString("real_name"));
        o.setObserveDate(rs.getString("observe_date"));
        o.setHabitat(rs.getString("habitat"));
        o.setQuantity(rs.getInt("quantity"));
        o.setBehavior(rs.getString("behavior"));
        o.setDescription(rs.getString("description"));
        o.setLongitude(rs.getBigDecimal("longitude"));
        o.setLatitude(rs.getBigDecimal("latitude"));
        o.setLocationSource(rs.getString("location_source"));
        o.setStatus(rs.getString("status"));
        o.setCreatedAt(rs.getString("created_at"));
        return o;
    }
}
