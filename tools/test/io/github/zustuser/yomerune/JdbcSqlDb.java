package io.github.zustuser.yomerune;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** SqlDb on top of sqlite-jdbc. Test code only (not part of the APK). */
final class JdbcSqlDb implements SqlDb {
    private final Connection c;

    private JdbcSqlDb(Connection c) {
        this.c = c;
    }

    static JdbcSqlDb open(String url, boolean foreignKeys) {
        try {
            Properties p = new Properties();
            p.setProperty("foreign_keys", foreignKeys ? "true" : "false");
            return new JdbcSqlDb(DriverManager.getConnection(url, p));
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private PreparedStatement prepare(String sql, Object[] args) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) {
            if (args[i] == null) {
                ps.setNull(i + 1, Types.NULL);
            } else {
                ps.setObject(i + 1, args[i]);
            }
        }
        return ps;
    }

    @Override
    public void exec(String sql, Object... args) {
        try (PreparedStatement ps = prepare(sql, args)) {
            ps.execute();
        } catch (SQLException e) {
            throw new RuntimeException(sql + " -> " + e.getMessage(), e);
        }
    }

    @Override
    public List<Object[]> query(String sql, Object... args) {
        try (PreparedStatement ps = prepare(sql, args); ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData md = rs.getMetaData();
            List<Object[]> out = new ArrayList<>();
            while (rs.next()) {
                Object[] row = new Object[md.getColumnCount()];
                for (int i = 0; i < row.length; i++) {
                    Object o = rs.getObject(i + 1);
                    row[i] = o instanceof Integer ? (Object) Long.valueOf((Integer) o) : o;
                }
                out.add(row);
            }
            return out;
        } catch (SQLException e) {
            throw new RuntimeException(sql + " -> " + e.getMessage(), e);
        }
    }

    @Override
    public void begin() {
        try {
            c.setAutoCommit(false);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void commit() {
        try {
            c.commit();
            c.setAutoCommit(true);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void rollback() {
        try {
            c.rollback();
            c.setAutoCommit(true);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}
