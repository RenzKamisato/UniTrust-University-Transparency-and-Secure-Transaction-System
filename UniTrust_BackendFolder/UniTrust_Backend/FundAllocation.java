import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

// Budget ng isang department sa isang category.
public class FundAllocation {
    private final String category;
    private final BigDecimal allocated;
    private final BigDecimal disbursed;

    public FundAllocation(String category, BigDecimal allocated, BigDecimal disbursed) {
        this.category = category;
        this.allocated = allocated == null ? BigDecimal.ZERO : allocated;
        this.disbursed = disbursed == null ? BigDecimal.ZERO : disbursed;
    }

    public String getCategory() { return category; }
    public BigDecimal getAllocated() { return allocated; }
    public BigDecimal getDisbursed() { return disbursed; }

    // Approved lang (nasa ledger, seq_no > 1) ang binabawas. Hindi kasama ang genesis block o pending.
    public BigDecimal getAvailable() {
        return allocated.subtract(disbursed);
    }

    public boolean canCover(BigDecimal amount) {
        return amount != null && amount.signum() > 0 && amount.compareTo(getAvailable()) <= 0;
    }

    public String toJson() {
        return "{\"category\":" + Json.quote(category)
            + ",\"allocated\":" + Json.quote(allocated.toPlainString())
            + ",\"disbursed\":" + Json.quote(disbursed.toPlainString())
            + ",\"available\":" + Json.quote(getAvailable().toPlainString()) + "}";
    }

    public static List<FundAllocation> findByDepartment(Connection conn, String department) throws SQLException {
        return findByDepartment(conn, UniversityCatalog.DEFAULT_UNIVERSITY, department);
    }

    // Allocations sa pinakabagong fiscal year ng napiling university.
    public static List<FundAllocation> findByDepartment(Connection conn, String university, String department)
            throws SQLException {
        String uni = (university == null || university.isBlank())
            ? UniversityCatalog.DEFAULT_UNIVERSITY
            : university;
        String sql = "SELECT e.category, a.allocated_amount, "
            + "(SELECT COALESCE(SUM(l.amount), 0) FROM ledger_blocks l "
            + " WHERE l.university = e.university AND l.department = a.department "
            + "   AND l.category = e.category AND l.seq_no > 1) AS disbursed "
            + "FROM department_allocations a JOIN budget_envelopes e ON e.id = a.envelope_id "
            + "WHERE e.university = ? AND a.department = ? "
            + "  AND e.fiscal_year = (SELECT MAX(fiscal_year) FROM budget_envelopes WHERE university = ?) "
            + "ORDER BY e.category";
        List<FundAllocation> result = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uni);
            ps.setString(2, department);
            ps.setString(3, uni);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new FundAllocation(
                        rs.getString("category"),
                        rs.getBigDecimal("allocated_amount"),
                        rs.getBigDecimal("disbursed")
                    ));
                }
            }
        }
        return result;
    }
}
