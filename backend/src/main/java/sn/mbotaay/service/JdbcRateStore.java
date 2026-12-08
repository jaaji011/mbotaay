package sn.mbotaay.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Compteurs partagés dans PostgreSQL (fonctions rate_* de la migration V10).
 * Chaque appel utilise SA PROPRE connexion en validation automatique, volontairement HORS de la transaction de la requête :
 * un échec de code doit rester compté même si la requête échoue et annule sa transaction.
 */
public final class JdbcRateStore implements RateStore {

    private final DataSource ds;

    public JdbcRateStore(DataSource ds) {
        this.ds = ds;
    }

    @Override
    public long retryAfter(String bucket, String key, int max, long windowSeconds) {
        return queryLong("select rate_retry_after(?, ?, ?, ?)", bucket, key, max, windowSeconds);
    }

    @Override
    public void record(String bucket, String key, int max, long windowSeconds) {
        queryLong("select 0 from (select rate_record(?, ?, ?, ?)) r", bucket, key, max, windowSeconds);
    }

    @Override
    public long hit(String bucket, String key, int max, long windowSeconds) {
        return queryLong("select rate_hit(?, ?, ?, ?)", bucket, key, max, windowSeconds);
    }

    @Override
    public void clear(String bucket, String key) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("select rate_clear(?, ?)")) {
            c.setAutoCommit(true);
            ps.setString(1, bucket);
            ps.setString(2, key);
            ps.execute();
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("rate_clear", e);
        }
    }

    @Override
    public boolean accountLocked(UUID userId) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("select security_account_locked(?)")) {
            c.setAutoCommit(true);
            ps.setObject(1, userId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() && rs.getBoolean(1); }
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("security_account_locked", e);
        }
    }

    @Override
    public boolean recordAccountStrike(UUID userId, String bucket) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("select security_record_account_strike(?, ?)")) {
            c.setAutoCommit(true);
            ps.setObject(1, userId);
            ps.setString(2, bucket);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() && rs.getBoolean(1); }
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("security_record_account_strike", e);
        }
    }

    @Override
    public void clearAccountStrikes(UUID userId, String bucket) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("select security_clear_account_strikes(?, ?)")) {
            c.setAutoCommit(true);
            ps.setObject(1, userId);
            ps.setString(2, bucket);
            ps.execute();
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("security_clear_account_strikes", e);
        }
    }

    private long queryLong(String sql, String bucket, String key, int max, long window) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            c.setAutoCommit(true);
            ps.setString(1, bucket);
            ps.setString(2, key);
            ps.setInt(3, max);
            ps.setInt(4, (int) window);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException(sql, e);
        }
    }
}
