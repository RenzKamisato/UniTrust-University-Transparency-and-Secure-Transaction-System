import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Budget Management: ceiling -> category envelopes -> department allocations (per university).
public class BudgetService {
    private static final Set<String> CATEGORIES = Set.of("Personnel Services", "MOOE", "Capital Outlay");
    private static final Set<String> DEPARTMENTS = Set.of(
        "College of Engineering",
        "College of Informatics and Computing Sciences",
        "College of Arts and Sciences",
        "College of Industrial Technology",
        "College of Accountancy, Business, Economics and International Hospitality Management"
    );

    public static Integer findLatestFiscalYear(Connection conn, String university) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT MAX(fiscal_year) FROM budget_envelopes WHERE university = ?")) {
            ps.setString(1, university);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                int year = rs.getInt(1);
                return rs.wasNull() ? null : year;
            }
        }
    }

    private static int latestFiscalYear(Connection conn, String university) throws SQLException {
        Integer year = findLatestFiscalYear(conn, university);
        if (year == null) return java.time.Year.now().getValue();
        return year;
    }

    public static BigDecimal ceiling(Connection conn, int year, boolean lock) throws SQLException {
        return ceiling(conn, year, UniversityCatalog.DEFAULT_UNIVERSITY, lock);
    }

    public static BigDecimal ceiling(Connection conn, int year, String university, boolean lock) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT university_total FROM budget_settings WHERE fiscal_year = ? AND university = ?"
                + (lock ? " FOR UPDATE" : ""))) {
            ps.setInt(1, year);
            ps.setString(2, university);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getBigDecimal(1);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(total_budget), 0) FROM budget_envelopes WHERE fiscal_year = ? AND university = ?"
                + (lock ? " FOR UPDATE" : ""))) {
            ps.setInt(1, year);
            ps.setString(2, university);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    public static BigDecimal ceiling(Connection conn) throws SQLException {
        return ceiling(conn, UniversityCatalog.DEFAULT_UNIVERSITY);
    }

    public static BigDecimal ceiling(Connection conn, String university) throws SQLException {
        Integer year = findLatestFiscalYear(conn, university);
        if (year == null) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT university_total FROM budget_settings WHERE university = ? ORDER BY fiscal_year DESC LIMIT 1")) {
                ps.setString(1, university);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBigDecimal(1);
                }
            }
            return null;
        }
        return ceiling(conn, year, university, false);
    }

    public static void applyChange(Connection conn, Map<String, String> data, int adminId) throws SQLException {
        applyChange(conn, data, adminId, UniversityCatalog.DEFAULT_UNIVERSITY);
    }

    public static void applyChange(Connection conn, Map<String, String> data, int adminId, String university)
            throws SQLException {
        String uni = (university == null || university.isBlank())
            ? UniversityCatalog.DEFAULT_UNIVERSITY
            : university;

        String type = data.getOrDefault("type", "").trim().toUpperCase();
        String department = data.getOrDefault("department", "").trim();
        String category = data.getOrDefault("category", "").trim();
        String reason = data.getOrDefault("reason", "").trim();
        String rawAmount = data.getOrDefault("amount", "").trim();

        if (!Set.of("UNIVERSITY", "ENVELOPE", "ALLOCATION").contains(type)) {
            throw new IllegalArgumentException("Invalid target component.");
        }
        if (!rawAmount.matches("-?\\d{1,11}(\\.\\d{1,2})?")) {
            throw new IllegalArgumentException("Enter a valid amount with up to two decimal places.");
        }
        BigDecimal delta = new BigDecimal(rawAmount).setScale(2, RoundingMode.HALF_UP);
        if (delta.signum() == 0) throw new IllegalArgumentException("The change amount cannot be zero.");
        if (reason.isEmpty()) throw new IllegalArgumentException("Enter a justification for this change.");
        if (reason.length() > 200) throw new IllegalArgumentException("Justification is too long.");
        if (!type.equals("UNIVERSITY") && !CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Invalid category.");
        }
        if (type.equals("ALLOCATION") && !DEPARTMENTS.contains(department)) {
            throw new IllegalArgumentException("Invalid department.");
        }

        conn.setAutoCommit(false);
        try {
            int year = latestFiscalYear(conn, uni);
            BigDecimal ceiling = ceiling(conn, year, uni, true);

            Map<String, Integer> envelopeIds = new LinkedHashMap<>();
            Map<String, BigDecimal> envelopes = new LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT id, category, total_budget FROM budget_envelopes WHERE fiscal_year = ? AND university = ? FOR UPDATE")) {
                ps.setInt(1, year);
                ps.setString(2, uni);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        envelopeIds.put(rs.getString("category"), rs.getInt("id"));
                        envelopes.put(rs.getString("category"), rs.getBigDecimal("total_budget"));
                    }
                }
            }
            BigDecimal envelopeTotal = envelopes.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

            Map<String, BigDecimal> allocations = new LinkedHashMap<>();
            Map<String, BigDecimal> allocatedByCategory = new LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT a.department, e.category, a.allocated_amount FROM department_allocations a "
                    + "JOIN budget_envelopes e ON e.id = a.envelope_id "
                    + "WHERE e.fiscal_year = ? AND e.university = ? FOR UPDATE")) {
                ps.setInt(1, year);
                ps.setString(2, uni);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        BigDecimal amount = rs.getBigDecimal("allocated_amount");
                        allocations.put(rs.getString("department") + "|" + rs.getString("category"), amount);
                        allocatedByCategory.merge(rs.getString("category"), amount, BigDecimal::add);
                    }
                }
            }

            if (type.equals("UNIVERSITY")) {
                BigDecimal updated = ceiling.add(delta);
                if (updated.compareTo(envelopeTotal) < 0) {
                    throw new IllegalArgumentException("The ceiling cannot go below the envelopes already set ("
                        + envelopeTotal.toPlainString() + ").");
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO budget_settings (fiscal_year, university, university_total) VALUES (?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE university_total = VALUES(university_total)")) {
                    ps.setInt(1, year);
                    ps.setString(2, uni);
                    ps.setBigDecimal(3, updated);
                    ps.executeUpdate();
                }
            } else if (type.equals("ENVELOPE")) {
                BigDecimal current = envelopes.getOrDefault(category, BigDecimal.ZERO);
                BigDecimal updated = current.add(delta);
                BigDecimal allocated = allocatedByCategory.getOrDefault(category, BigDecimal.ZERO);
                if (delta.signum() > 0 && envelopeTotal.add(delta).compareTo(ceiling) > 0) {
                    throw new IllegalArgumentException("Over the ceiling. Maximum increase is "
                        + ceiling.subtract(envelopeTotal).toPlainString() + ".");
                }
                if (updated.compareTo(allocated) < 0) {
                    throw new IllegalArgumentException("The envelope cannot go below what departments already have ("
                        + allocated.toPlainString() + ").");
                }
                if (envelopeIds.containsKey(category)) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE budget_envelopes SET total_budget = ? WHERE id = ?")) {
                        ps.setBigDecimal(1, updated);
                        ps.setInt(2, envelopeIds.get(category));
                        ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO budget_envelopes (fiscal_year, university, category, total_budget) VALUES (?, ?, ?, ?)")) {
                        ps.setInt(1, year);
                        ps.setString(2, uni);
                        ps.setString(3, category);
                        ps.setBigDecimal(4, updated);
                        ps.executeUpdate();
                    }
                }
            } else {
                if (!envelopes.containsKey(category)) {
                    throw new IllegalArgumentException("No envelope for this category in " + uni + ".");
                }
                String key = department + "|" + category;
                BigDecimal current = allocations.getOrDefault(key, BigDecimal.ZERO);
                BigDecimal updated = current.add(delta);
                BigDecimal allocated = allocatedByCategory.getOrDefault(category, BigDecimal.ZERO);
                BigDecimal spent = disbursed(conn, uni, department, category);
                if (delta.signum() > 0 && allocated.add(delta).compareTo(envelopes.get(category)) > 0) {
                    throw new IllegalArgumentException("Over the envelope. Maximum increase is "
                        + envelopes.get(category).subtract(allocated).toPlainString() + ".");
                }
                if (updated.compareTo(spent) < 0) {
                    throw new IllegalArgumentException("The allocation cannot go below what is already disbursed ("
                        + spent.toPlainString() + ").");
                }
                if (allocations.containsKey(key)) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE department_allocations SET allocated_amount = ? WHERE department = ? AND envelope_id = ?")) {
                        ps.setBigDecimal(1, updated);
                        ps.setString(2, department);
                        ps.setInt(3, envelopeIds.get(category));
                        ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO department_allocations (envelope_id, department, allocated_amount) VALUES (?, ?, ?)")) {
                        ps.setInt(1, envelopeIds.get(category));
                        ps.setString(2, department);
                        ps.setBigDecimal(3, updated);
                        ps.executeUpdate();
                    }
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO budget_changes (change_type, department, category, delta, reason, actor_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, type);
                ps.setString(2, type.equals("ALLOCATION") ? department : null);
                ps.setString(3, type.equals("UNIVERSITY") ? null : category);
                ps.setBigDecimal(4, delta);
                ps.setString(5, "[" + uni + "] " + reason);
                ps.setInt(6, adminId);
                ps.executeUpdate();
            }
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public static String summaryJson(Connection conn) throws SQLException {
        return summaryJson(conn, UniversityCatalog.DEFAULT_UNIVERSITY);
    }

    public static String summaryJson(Connection conn, String university) throws SQLException {
        String uni = (university == null || university.isBlank())
            ? UniversityCatalog.DEFAULT_UNIVERSITY
            : university;
        int year = latestFiscalYear(conn, uni);
        BigDecimal uniTotal = ceiling(conn, year, uni, false);

        List<String> envEntries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT category, total_budget FROM budget_envelopes WHERE fiscal_year = ? AND university = ? ORDER BY category")) {
            ps.setInt(1, year);
            ps.setString(2, uni);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    envEntries.add(Json.quote(rs.getString("category")) + ":"
                        + rs.getBigDecimal("total_budget").toPlainString());
                }
            }
        }

        List<String> allocEntries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT d.department, e.category, d.allocated_amount "
                + "FROM department_allocations d "
                + "JOIN budget_envelopes e ON e.id = d.envelope_id "
                + "WHERE e.fiscal_year = ? AND e.university = ? ORDER BY d.department, e.category")) {
            ps.setInt(1, year);
            ps.setString(2, uni);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    allocEntries.add("{\"department\":" + Json.quote(rs.getString("department"))
                        + ",\"category\":" + Json.quote(rs.getString("category"))
                        + ",\"amount\":" + rs.getBigDecimal("allocated_amount").toPlainString() + "}");
                }
            }
        }

        List<String> disbursedEntries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT department, category, COALESCE(SUM(amount), 0) AS total "
                + "FROM ledger_blocks WHERE seq_no > 1 AND university = ? GROUP BY department, category")) {
            ps.setString(1, uni);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    disbursedEntries.add("{\"department\":" + Json.quote(rs.getString("department"))
                        + ",\"category\":" + Json.quote(rs.getString("category"))
                        + ",\"amount\":" + rs.getBigDecimal("total").toPlainString() + "}");
                }
            }
        }

        return "{\"university\":" + Json.quote(uni)
            + ",\"universityTotal\":" + uniTotal.toPlainString()
            + ",\"envelopes\":{" + String.join(",", envEntries) + "}"
            + ",\"allocations\":[" + String.join(",", allocEntries) + "]"
            + ",\"disbursed\":[" + String.join(",", disbursedEntries) + "]"
            + ",\"history\":" + historyJson(conn)
            + ",\"disbursements\":" + disbursementsJson(conn, uni) + "}";
    }

    private static BigDecimal disbursed(Connection conn, String university, String department, String category)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(amount), 0) FROM ledger_blocks "
                + "WHERE university = ? AND department = ? AND category = ? AND seq_no > 1")) {
            ps.setString(1, university);
            ps.setString(2, department);
            ps.setString(3, category);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    public static String historyJson(Connection conn) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT change_type, department, category, delta, reason, created_at FROM budget_changes ORDER BY id DESC LIMIT 50");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp ts = rs.getTimestamp("created_at");
                String createdAt = ts != null ? ts.toInstant().toString() : "";
                rows.add("{\"type\":" + Json.quote(rs.getString("change_type"))
                    + ",\"department\":" + Json.quote(rs.getString("department"))
                    + ",\"category\":" + Json.quote(rs.getString("category"))
                    + ",\"delta\":" + rs.getBigDecimal("delta").toPlainString()
                    + ",\"reason\":" + Json.quote(rs.getString("reason"))
                    + ",\"createdAt\":" + Json.quote(createdAt) + "}");
            }
        }
        return "[" + String.join(",", rows) + "]";
    }

    public static String disbursementsJson(Connection conn) throws SQLException {
        return disbursementsJson(conn, UniversityCatalog.DEFAULT_UNIVERSITY);
    }

    public static String disbursementsJson(Connection conn, String university) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT l.seq_no, l.reference_no, l.department, l.category, l.amount, l.recorded_at, "
                + "COALESCE(r.project_title, '') AS project_title FROM ledger_blocks l "
                + "LEFT JOIN fund_requests r ON r.id = l.request_id "
                + "WHERE l.seq_no > 1 AND l.university = ? ORDER BY l.seq_no DESC")) {
            ps.setString(1, university);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("recorded_at");
                    String recordedAt = ts != null ? ts.toInstant().toString() : "";
                    rows.add("{\"blockNo\":" + rs.getInt("seq_no")
                        + ",\"referenceNo\":" + Json.quote(rs.getString("reference_no"))
                        + ",\"projectTitle\":" + Json.quote(rs.getString("project_title"))
                        + ",\"department\":" + Json.quote(rs.getString("department"))
                        + ",\"category\":" + Json.quote(rs.getString("category"))
                        + ",\"amount\":" + rs.getBigDecimal("amount").toPlainString()
                        + ",\"recordedAt\":" + Json.quote(recordedAt) + "}");
                }
            }
        }
        return "[" + String.join(",", rows) + "]";
    }
}
