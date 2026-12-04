import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Mga database operation para sa fund requests.
public class RequestService {

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    public static String submit(Connection conn, FundRequest request, int userId, String department)
            throws SQLException {
        return submit(conn, request, userId, department, UniversityCatalog.DEFAULT_UNIVERSITY);
    }

    public static String submit(Connection conn, FundRequest request, int userId, String department, String university)
            throws SQLException {
        String uni = (university == null || university.isBlank())
            ? UniversityCatalog.DEFAULT_UNIVERSITY
            : university;
        DepartmentHead head = new DepartmentHead(userId, "", "", department);
        if (!head.canSubmitForDepartment(department)) {
            throw new IllegalArgumentException("Invalid department account.");
        }

        String referenceNo = "UT-" + java.time.Year.now() + "-"
            + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        conn.setAutoCommit(false);
        try {
            try (PreparedStatement lockPs = conn.prepareStatement(
                    "SELECT id FROM department_allocations WHERE department = ? FOR UPDATE")) {
                lockPs.setString(1, department);
                lockPs.executeQuery().close();
            }

            FundAllocation allocation = FundAllocation.findByDepartment(conn, uni, department).stream()
                .filter(item -> item.getCategory().equals(request.getCategory()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Your department has no allocation for this category."));
            if (!allocation.canCover(request.getAmount())) {
                throw new IllegalArgumentException("Amount exceeds the available balance.");
            }

            int requestId;
            String insert = "INSERT INTO fund_requests (reference_no, university, department, category, project_title, "
                + "recipient, project_scope, target_output, intended_supplier, quotation_ref, "
                + "supporting_notes, amount, status, created_by) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?)";
            try (PreparedStatement ps = conn.prepareStatement(insert, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, referenceNo);
                ps.setString(2, uni);
                ps.setString(3, department);
                ps.setString(4, request.getCategory());
                ps.setString(5, request.getProjectTitle());
                ps.setString(6, request.getRecipient());
                ps.setString(7, request.getProjectScope());
                ps.setString(8, request.getTargetOutput());
                ps.setString(9, request.getSupplier());
                ps.setString(10, request.getQuotationRef());
                ps.setString(11, request.getNotes());
                ps.setBigDecimal(12, request.getAmount());
                ps.setInt(13, userId);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    requestId = keys.getInt(1);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO request_history (request_id, revision_no, actor_id, actor_role, action) "
                    + "VALUES (?, 1, ?, 'DEPARTMENT', 'SUBMIT')")) {
                ps.setInt(1, requestId);
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
        return referenceNo;
    }

    public static void audit(Connection conn, Map<String, String> data, int auditorId) throws SQLException {
        audit(conn, data, auditorId, null);
    }

    public static void audit(Connection conn, Map<String, String> data, int auditorId, String university)
            throws SQLException {
        String referenceNo = data.getOrDefault("referenceNo", "").trim();
        String action = data.getOrDefault("action", "").trim().toUpperCase();
        String remarks = data.getOrDefault("remarks", "").trim();

        boolean docsComplete = "true".equalsIgnoreCase(data.get("documentsChecked"))
                            || "true".equalsIgnoreCase(data.get("docsComplete"))
                            || "true".equalsIgnoreCase(data.get("quotationChecked"))
                            || "true".equalsIgnoreCase(data.get("checked"));

        String inspectionText = data.getOrDefault("inspection",
                                data.getOrDefault("inspectionResult",
                                data.getOrDefault("inspectionPassed", ""))).trim();

        boolean inspectionPassed = !inspectionText.isEmpty()
            && !"false".equalsIgnoreCase(inspectionText)
            && !"fail".equalsIgnoreCase(inspectionText)
            && !"failed".equalsIgnoreCase(inspectionText);

        if (referenceNo.isEmpty()) {
            throw new IllegalArgumentException("Reference number is required.");
        }

        conn.setAutoCommit(false);
        try {
            int requestId;
            int revisionNo;
            String currentStatus;
            String reqUniversity;

            String selectSql = "SELECT id, revision_no, status, university FROM fund_requests WHERE reference_no = ? FOR UPDATE";
            try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
                ps.setString(1, referenceNo);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Request not found.");
                    requestId = rs.getInt("id");
                    revisionNo = rs.getInt("revision_no");
                    currentStatus = rs.getString("status");
                    reqUniversity = rs.getString("university");
                }
            }

            if (university != null && !university.isBlank() && !university.equalsIgnoreCase(reqUniversity)) {
                throw new IllegalArgumentException("Access denied: request belongs to another university.");
            }
            if (!"SUBMITTED".equals(currentStatus)) {
                throw new ConflictException("This request is no longer waiting for audit. Reload the page.");
            }
            String sentRevision = data.get("revisionNo");
            if (sentRevision == null || !sentRevision.equals(String.valueOf(revisionNo))) {
                throw new ConflictException("This request was changed. Reload the page.");
            }

            String fullRemarks = remarks;
            if (!inspectionText.isEmpty() && !"true".equalsIgnoreCase(inspectionText)) {
                fullRemarks = remarks.isEmpty()
                    ? "[Inspection: " + inspectionText + "]"
                    : "[Inspection: " + inspectionText + "] " + remarks;
            }

            Auditor auditor = new Auditor(auditorId, "", "Auditor", "Audit");
            String newDbStatus;
            int inspectionFlag = 0;

            switch (action) {
                case "VERIFY":
                    if (!auditor.verifyDocuments(docsComplete, inspectionPassed)) {
                        throw new IllegalArgumentException("To verify, confirm the documents and enter the inspection result.");
                    }
                    newDbStatus = "VERIFIED";
                    inspectionFlag = 1;
                    break;
                case "RETURN":
                    if (remarks.isEmpty()) {
                        throw new IllegalArgumentException("Remarks are required when returning for revision.");
                    }
                    newDbStatus = "REVISION_REQUIRED";
                    break;
                case "SUSPEND":
                    if (remarks.isEmpty()) {
                        throw new IllegalArgumentException("Remarks are required when suspending a request.");
                    }
                    newDbStatus = "SUSPENDED";
                    break;
                case "REJECT":
                    if (remarks.isEmpty()) {
                        throw new IllegalArgumentException("Remarks are required when rejecting a request.");
                    }
                    newDbStatus = "REJECTED";
                    break;
                default:
                    throw new IllegalArgumentException("Invalid audit action: " + action);
            }

            String updateSql = "UPDATE fund_requests SET status = ?, is_inspection_passed = ?, auditor_id = ?, "
                + "auditor_remarks = ?, documents_checked = ?, inspection_result = ?, audited_at = NOW() WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setString(1, newDbStatus);
                ps.setInt(2, inspectionFlag);
                ps.setInt(3, auditorId);
                ps.setString(4, fullRemarks);
                ps.setBoolean(5, "VERIFY".equals(action) && docsComplete);
                ps.setString(6, inspectionText);
                ps.setInt(7, requestId);
                ps.executeUpdate();
            }

            String histSql = "INSERT INTO request_history (request_id, revision_no, actor_id, actor_role, action, remarks) "
                + "VALUES (?, ?, ?, 'AUDITOR', ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(histSql)) {
                ps.setInt(1, requestId);
                ps.setInt(2, revisionNo);
                ps.setInt(3, auditorId);
                ps.setString(4, action);
                ps.setString(5, fullRemarks);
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

    public static String resubmit(Connection conn, Map<String, String> data, int userId, String department)
            throws SQLException {
        return resubmit(conn, data, userId, department, UniversityCatalog.DEFAULT_UNIVERSITY);
    }

    public static String resubmit(Connection conn, Map<String, String> data, int userId, String department, String university)
            throws SQLException {
        String uni = (university == null || university.isBlank())
            ? UniversityCatalog.DEFAULT_UNIVERSITY
            : university;
        String referenceNo = data.getOrDefault("referenceNo", "").trim();
        if (referenceNo.isEmpty()) {
            throw new IllegalArgumentException("Reference number is required.");
        }
        FundRequest req = new FundRequest(data);
        DepartmentHead head = new DepartmentHead(userId, "", "", department);

        conn.setAutoCommit(false);
        try {
            int requestId;
            int newRevisionNo;

            String selectSql = "SELECT id, revision_no, status, department, university FROM fund_requests WHERE reference_no = ? FOR UPDATE";
            try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
                ps.setString(1, referenceNo);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Request not found.");
                    if (!uni.equalsIgnoreCase(rs.getString("university"))) {
                        throw new IllegalArgumentException("You can only resubmit requests belonging to your university.");
                    }
                    if (!head.canSubmitForDepartment(rs.getString("department"))) {
                        throw new IllegalArgumentException("You can only resubmit requests belonging to your department.");
                    }
                    if (!"REVISION_REQUIRED".equals(rs.getString("status"))) {
                        throw new ConflictException("Only requests returned for revision can be resubmitted.");
                    }
                    String sentRevision = data.get("revisionNo");
                    if (sentRevision == null || !sentRevision.equals(String.valueOf(rs.getInt("revision_no")))) {
                        throw new ConflictException("This request was changed. Reload the page.");
                    }
                    requestId = rs.getInt("id");
                    newRevisionNo = rs.getInt("revision_no") + 1;
                }
            }

            try (PreparedStatement lockPs = conn.prepareStatement(
                    "SELECT id FROM department_allocations WHERE department = ? FOR UPDATE")) {
                lockPs.setString(1, department);
                lockPs.executeQuery().close();
            }

            FundAllocation allocation = FundAllocation.findByDepartment(conn, uni, department).stream()
                .filter(item -> item.getCategory().equals(req.getCategory()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No allocation found for this category."));
            if (!allocation.canCover(req.getAmount())) {
                throw new IllegalArgumentException("Amount exceeds the available balance.");
            }

            String updateSql = "UPDATE fund_requests SET status = 'SUBMITTED', revision_no = ?, category = ?, "
                + "project_title = ?, recipient = ?, project_scope = ?, target_output = ?, "
                + "intended_supplier = ?, quotation_ref = ?, supporting_notes = ?, amount = ?, "
                + "documents_checked = 0, inspection_result = NULL, is_inspection_passed = 0 WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setInt(1, newRevisionNo);
                ps.setString(2, req.getCategory());
                ps.setString(3, req.getProjectTitle());
                ps.setString(4, req.getRecipient());
                ps.setString(5, req.getProjectScope());
                ps.setString(6, req.getTargetOutput());
                ps.setString(7, req.getSupplier());
                ps.setString(8, req.getQuotationRef());
                ps.setString(9, req.getNotes());
                ps.setBigDecimal(10, req.getAmount());
                ps.setInt(11, requestId);
                ps.executeUpdate();
            }

            String histSql = "INSERT INTO request_history (request_id, revision_no, actor_id, actor_role, action) "
                + "VALUES (?, ?, ?, 'DEPARTMENT', 'RESUBMIT')";
            try (PreparedStatement ps = conn.prepareStatement(histSql)) {
                ps.setInt(1, requestId);
                ps.setInt(2, newRevisionNo);
                ps.setInt(3, userId);
                ps.executeUpdate();
            }

            conn.commit();
            return referenceNo;
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public static String listAsJson(Connection conn, String department) throws SQLException {
        return listAsJson(conn, department, null);
    }

    public static String listAsJson(Connection conn, String department, String university) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM fund_requests WHERE 1=1");
        if (university != null && !university.isBlank()) sql.append(" AND university = ?");
        if (department != null && !department.isBlank()) sql.append(" AND department = ?");
        sql.append(" ORDER BY id DESC");

        List<String> rows = new ArrayList<>();
        Map<String, List<FundAllocation>> allocationCache = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int idx = 1;
            if (university != null && !university.isBlank()) ps.setString(idx++, university);
            if (department != null && !department.isBlank()) ps.setString(idx++, department);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(rowToJson(conn, rs, allocationCache));
            }
        }
        return "{\"requests\":[" + String.join(",", rows) + "]}";
    }

    public static String trackByReferenceJson(Connection conn, String referenceNo) throws SQLException {
        if (referenceNo == null || referenceNo.isBlank()) {
            throw new IllegalArgumentException("Reference number is required.");
        }
        String sql = "SELECT * FROM fund_requests WHERE reference_no = ? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, referenceNo.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;

                int requestId = rs.getInt("id");
                String ref = rs.getString("reference_no");
                int rev = rs.getInt("revision_no");
                String dept = rs.getString("department");
                String cat = rs.getString("category");
                BigDecimal amt = rs.getBigDecimal("amount");
                String status = FundRequest.toPageStatus(rs.getString("status"));
                Timestamp createdTs = rs.getTimestamp("created_at");
                String createdAt = createdTs != null ? createdTs.toInstant().toString() : "";

                String docHash = FundRequest.computeDocumentHash(
                    ref, rev, dept, cat, amt,
                    rs.getString("project_title"),
                    rs.getString("recipient"),
                    rs.getString("intended_supplier"),
                    rs.getString("quotation_ref"),
                    rs.getString("project_scope"),
                    rs.getString("target_output"),
                    rs.getString("supporting_notes")
                );

                Integer blockNo = null;
                String entryHash = null;
                if ("APPROVED".equals(status)) {
                    try (PreparedStatement lps = conn.prepareStatement(
                            "SELECT seq_no, entry_hash FROM ledger_blocks WHERE request_id = ? LIMIT 1")) {
                        lps.setInt(1, requestId);
                        try (ResultSet lrs = lps.executeQuery()) {
                            if (lrs.next()) {
                                blockNo = lrs.getInt("seq_no");
                                entryHash = lrs.getString("entry_hash");
                            }
                        }
                    }
                }

                return "{\"referenceNo\":" + Json.quote(ref)
                    + ",\"university\":" + Json.quote(rs.getString("university"))
                    + ",\"department\":" + Json.quote(dept)
                    + ",\"status\":" + Json.quote(status)
                    + ",\"revisionNo\":" + rev
                    + ",\"category\":" + Json.quote(cat)
                    + ",\"amount\":" + Json.quote(amt.toPlainString())
                    + ",\"projectTitle\":" + Json.quote(rs.getString("project_title"))
                    + ",\"createdAt\":" + Json.quote(createdAt)
                    + ",\"blockNo\":" + (blockNo == null ? "null" : blockNo)
                    + ",\"entryHash\":" + (entryHash == null ? "null" : Json.quote(entryHash))
                    + ",\"documentHash\":" + Json.quote(docHash)
                    + ",\"history\":" + historyAsJson(conn, requestId) + "}";
            }
        }
    }

    private static String rowToJson(Connection conn, ResultSet rs, Map<String, List<FundAllocation>> cache)
            throws SQLException {
        String university = rs.getString("university");
        String department = rs.getString("department");
        String category = rs.getString("category");
        String cacheKey = university + "|" + department;
        List<FundAllocation> deptAllocations = cache.get(cacheKey);
        if (deptAllocations == null) {
            deptAllocations = FundAllocation.findByDepartment(conn, university, department);
            cache.put(cacheKey, deptAllocations);
        }
        BigDecimal available = deptAllocations.stream()
            .filter(item -> item.getCategory().equals(category))
            .map(FundAllocation::getAvailable)
            .findFirst()
            .orElse(null);

        String referenceNo = rs.getString("reference_no");
        int revisionNo = rs.getInt("revision_no");
        BigDecimal amount = rs.getBigDecimal("amount");
        String projectTitle = rs.getString("project_title");
        String recipient = rs.getString("recipient");
        String supplier = rs.getString("intended_supplier");
        String quotationRef = rs.getString("quotation_ref");
        String projectScope = rs.getString("project_scope");
        String targetOutput = rs.getString("target_output");
        String notes = rs.getString("supporting_notes");
        String docHash = FundRequest.computeDocumentHash(
            referenceNo, revisionNo, department, category, amount,
            projectTitle, recipient, supplier, quotationRef, projectScope, targetOutput, notes
        );

        return "{\"referenceNo\":" + Json.quote(referenceNo)
            + ",\"university\":" + Json.quote(university)
            + ",\"department\":" + Json.quote(department)
            + ",\"status\":" + Json.quote(FundRequest.toPageStatus(rs.getString("status")))
            + ",\"revisionNo\":" + revisionNo
            + ",\"category\":" + Json.quote(category)
            + ",\"amount\":" + Json.quote(amount.toPlainString())
            + ",\"availableBalance\":" + Json.quote(available == null ? "" : available.toPlainString())
            + ",\"projectTitle\":" + Json.quote(projectTitle)
            + ",\"recipient\":" + Json.quote(recipient)
            + ",\"supplier\":" + Json.quote(supplier)
            + ",\"quotationRef\":" + Json.quote(quotationRef)
            + ",\"projectScope\":" + Json.quote(projectScope)
            + ",\"targetOutput\":" + Json.quote(targetOutput)
            + ",\"notes\":" + Json.quote(notes)
            + ",\"documentHash\":" + Json.quote(docHash)
            + ",\"history\":" + historyAsJson(conn, rs.getInt("id")) + "}";
    }

    private static String historyAsJson(Connection conn, int requestId) throws SQLException {
        List<String> entries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT actor_role, action, remarks FROM request_history WHERE request_id = ? ORDER BY id")) {
            ps.setInt(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add("{\"actorRole\":" + Json.quote(rs.getString("actor_role"))
                        + ",\"action\":" + Json.quote(rs.getString("action"))
                        + ",\"remarks\":" + Json.quote(rs.getString("remarks")) + "}");
                }
            }
        }
        return "[" + String.join(",", entries) + "]";
    }
}
