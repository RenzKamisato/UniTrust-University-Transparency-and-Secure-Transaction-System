import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Main {
    private static final String COOKIE_NAME = "UNITRUST_SESSION";
    private static final long SESSION_TTL_MILLIS = 8L * 60L * 60L * 1000L;
    private static final Map<String, SessionUser> SESSIONS = new ConcurrentHashMap<>();

    private static final Set<String> ALLOWED_HTML_FILES = Set.of(
        "index.html",
        "dashboard.html",
        "ledger.html",
        "login.html",
        "tracking.html",
        "allocation.html",
        "request.html",
        "auditor.html",
        "approval.html"
    );

    private static final List<Path> SEARCH_DIRS = List.of(
        Paths.get("."),
        Paths.get("UniTrust2026"),
        Paths.get("../UniTrust2026"),
        Paths.get("web"),
        Paths.get("public"),
        Paths.get("frontend"),
        Paths.get("../frontend"),
        Paths.get("src/main/resources/static")
    );

    static class SessionUser {
        final int id;
        final String username;
        final String email;
        final String fullName;
        final String role;
        final String department;
        final String university;
        final long expiresAtMillis;

        SessionUser(int id, String username, String email, String fullName,
                    String role, String department, String university) {
            this.id = id;
            this.username = username;
            this.email = email;
            this.fullName = fullName;
            this.role = role;
            this.department = department;
            this.university = university;
            this.expiresAtMillis = System.currentTimeMillis() + SESSION_TTL_MILLIS;
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expiresAtMillis;
        }

        User toDomainUser() {
            return User.fromRole(id, email, fullName, role, department, university);
        }
    }

    public static void main(String[] args) throws IOException {
        int port = resolvePort();
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        // Authentication Endpoints
        server.createContext("/api/auth/login", new LoginHandler());
        server.createContext("/api/auth/signup", new SignupHandler());
        server.createContext("/api/auth/universities", new UniversitiesHandler());
        server.createContext("/api/auth/me", new MeHandler());
        server.createContext("/api/auth/logout", new LogoutHandler());

        // Public Explorer, Tracking & Dashboard Endpoints
        server.createContext("/api/ledger", new LedgerHandler());
        server.createContext("/api/dashboard", new DashboardHandler());
        server.createContext("/api/tracking", new TrackingHandler());

        // Budget Envelopes & Management Endpoints
        server.createContext("/api/budgets/mine", new MyBudgetHandler());
        server.createContext("/api/budgets", new BudgetHandler());

        // Requisition Workflow Endpoints (Submit, Audit, Decision/Approval, Resubmit, Track)
        server.createContext("/api/requests", new RequestsHandler());

        // Static HTML File Serving
        server.createContext("/", new StaticHtmlHandler());

        server.setExecutor(null);
        server.start();

        System.out.println("==================================================");
        System.out.println(" [OK] UniTrust Web Server is RUNNING on port: " + port);
        System.out.println(" Local URL: http://localhost:" + port + "/index.html");
        System.out.println("==================================================");
    }

    private static int resolvePort() {
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            try {
                return Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
                System.err.println("Invalid PORT env var '" + envPort + "', falling back to 8080.");
            }
        }
        return 8080;
    }

    // =========================================================================
    // 1. STATIC HTML HANDLER
    // =========================================================================
    static class StaticHtmlHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendText(exchange, "Method Not Allowed", 405, "text/plain; charset=UTF-8");
                return;
            }

            String rawPath = exchange.getRequestURI().getPath();
            String fileName = (rawPath == null || rawPath.equals("/") || rawPath.isBlank())
                ? "index.html"
                : rawPath.replaceFirst("^/+", "");

            if (fileName.contains("..") || fileName.contains("/")) {
                sendText(exchange, "Forbidden", 403, "text/plain; charset=UTF-8");
                return;
            }

            if (!ALLOWED_HTML_FILES.contains(fileName)) {
                sendText(exchange, "Not Found: " + fileName, 404, "text/plain; charset=UTF-8");
                return;
            }

            Path resolved = findHtmlFile(fileName);
            if (resolved == null) {
                sendText(exchange, "HTML file not found on server: " + fileName, 404, "text/plain; charset=UTF-8");
                return;
            }

            byte[] bytes = Files.readAllBytes(resolved);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }

        private Path findHtmlFile(String fileName) {
            for (Path dir : SEARCH_DIRS) {
                Path candidate = dir.resolve(fileName).normalize();
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    // =========================================================================
    // 2. AUTHENTICATION (UNIVERSITIES, SIGNUP, LOGIN, ME, LOGOUT)
    // =========================================================================
    static class UniversitiesHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, "Method not allowed.", 405);
                return;
            }
            sendJson(exchange, UniversityCatalog.toJson(), 200);
        }
    }

    static class SignupHandler implements HttpHandler {
        private static final Set<String> VALID_DEPARTMENTS = Set.of(
            "College of Engineering",
            "College of Informatics and Computing Sciences",
            "College of Arts and Sciences",
            "College of Industrial Technology",
            "College of Accountancy, Business, Economics and International Hospitality Management"
        );

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, "Method not allowed.", 405);
                return;
            }
            if (!isSameOriginJson(exchange)) {
                sendError(exchange, "Request blocked.", 403);
                return;
            }

            Map<String, String> payload;
            try {
                payload = Json.parseObject(readBody(exchange));
            } catch (IllegalArgumentException e) {
                sendError(exchange, "Invalid JSON request body.", 400);
                return;
            }

            String fullName = clean(payload.get("fullName"));
            String username = clean(payload.get("username"));
            String email = clean(payload.get("email")).toLowerCase(Locale.ROOT);
            String universityName = clean(payload.get("university"));
            String rawRole = clean(payload.get("role"));
            String departmentInput = clean(payload.get("department"));
            String password = payload.getOrDefault("password", "");
            String confirmPassword = payload.getOrDefault("confirmPassword", "");
            String staffCode = clean(payload.get("staffCode"));

            if (fullName.isEmpty() || fullName.length() > 100) {
                sendError(exchange, "Full name is required (up to 100 characters).", 400);
                return;
            }
            if (!username.matches("^[a-zA-Z0-9._-]{3,50}$")) {
                sendError(exchange, "Username must be 3-50 characters (letters, numbers, ., _, -).", 400);
                return;
            }

            UniversityCatalog.University university = UniversityCatalog.findByName(universityName);
            if (university == null) {
                sendError(exchange, "Please select a recognized university in Batangas.", 400);
                return;
            }
            if (!UniversityCatalog.isValidEmailSyntax(email)) {
                sendError(exchange, "Enter a valid institutional email address.", 400);
                return;
            }
            if (!UniversityCatalog.isAllowedEmailForUniversity(university.getName(), email)) {
                sendError(exchange,
                    "Email domain must match " + university.getName() + " ("
                        + String.join(", ", university.getAllowedDomains()) + ").",
                    400);
                return;
            }

            String normalizedRole = normalizeRole(rawRole);
            if (normalizedRole == null) {
                sendError(exchange, "Please select a valid role (Student, Department, Auditor, or Admin).", 400);
                return;
            }

            String dbRole;
            String resolvedDepartment;
            switch (normalizedRole) {
                case "STUDENT":
                    dbRole = "STUDENT";
                    if (!departmentInput.isEmpty() && !VALID_DEPARTMENTS.contains(departmentInput)) {
                        sendError(exchange, "Invalid college selection.", 400);
                        return;
                    }
                    resolvedDepartment = departmentInput.isEmpty() ? "Student Body" : departmentInput;
                    break;
                case "DEPARTMENT":
                    dbRole = "DEPARTMENT_HEAD";
                    if (!VALID_DEPARTMENTS.contains(departmentInput)) {
                        sendError(exchange, "Department accounts must select a valid college.", 400);
                        return;
                    }
                    resolvedDepartment = departmentInput;
                    break;
                case "AUDITOR":
                    dbRole = "AUDITOR";
                    resolvedDepartment = "Audit & Internal Control Office";
                    break;
                case "ADMIN":
                    dbRole = "ADMIN_OFFICER";
                    resolvedDepartment = "Central Administration";
                    break;
                default:
                    sendError(exchange, "Unsupported role.", 400);
                    return;
            }

            if (!"STUDENT".equals(normalizedRole)) {
                String expectedCode = System.getenv("UNITRUST_STAFF_CODE_" + normalizedRole);
                if (expectedCode != null && !expectedCode.isBlank()) {
                    if (!MessageDigest.isEqual(
                            expectedCode.trim().getBytes(StandardCharsets.UTF_8),
                            staffCode.getBytes(StandardCharsets.UTF_8))) {
                        sendError(exchange, "Invalid staff authorization code for " + normalizedRole + ".", 403);
                        return;
                    }
                }
            }

            if (password.length() < 8 || password.length() > 128) {
                sendError(exchange, "Password must be 8 to 128 characters long.", 400);
                return;
            }
            if (!confirmPassword.isEmpty() && !"null".equals(confirmPassword) && !password.equals(confirmPassword)) {
                sendError(exchange, "Passwords do not match.", 400);
                return;
            }

            String passwordHash = HashUtil.hashPassword(password);

            try (Connection conn = DBConnection.getConnection()) {
                try (PreparedStatement checkPs = conn.prepareStatement(
                        "SELECT username, email FROM users WHERE username = ? OR LOWER(email) = LOWER(?) LIMIT 1")) {
                    checkPs.setString(1, username);
                    checkPs.setString(2, email);
                    try (ResultSet rs = checkPs.executeQuery()) {
                        if (rs.next()) {
                            if (username.equalsIgnoreCase(rs.getString("username"))) {
                                sendError(exchange, "Username is already taken.", 409);
                            } else {
                                sendError(exchange, "An account with this institutional email already exists.", 409);
                            }
                            return;
                        }
                    }
                }

                String insertSql = "INSERT INTO users (email, username, password_hash, full_name, role, department, university) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement insertPs = conn.prepareStatement(insertSql)) {
                    insertPs.setString(1, email);
                    insertPs.setString(2, username);
                    insertPs.setString(3, passwordHash);
                    insertPs.setString(4, fullName);
                    insertPs.setString(5, dbRole);
                    insertPs.setString(6, resolvedDepartment);
                    insertPs.setString(7, university.getName());
                    insertPs.executeUpdate();
                }

                sendJson(exchange,
                    "{\"message\":\"Account created. Please sign in.\","
                        + "\"username\":" + Json.quote(username) + ","
                        + "\"role\":" + Json.quote(normalizedRole) + ","
                        + "\"university\":" + Json.quote(university.getName()) + "}",
                    201);
            } catch (SQLIntegrityConstraintViolationException e) {
                sendError(exchange, "Username or institutional email already exists.", 409);
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error. Check the Java terminal.", 500);
            }
        }

        private static String clean(String value) {
            if (value == null || "null".equals(value)) return "";
            return value.trim();
        }
    }

    static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, "{\"error\":\"Method not allowed\"}", 405);
                return;
            }
            if (!isSameOriginJson(exchange)) {
                sendError(exchange, "Request blocked.", 403);
                return;
            }

            Map<String, String> payload;
            try {
                payload = Json.parseObject(readBody(exchange));
            } catch (IllegalArgumentException e) {
                sendError(exchange, "Invalid JSON request body.", 400);
                return;
            }

            String identifier = payload.getOrDefault("username",
                payload.getOrDefault("identifier", payload.getOrDefault("email", "")));
            if ("null".equals(identifier)) identifier = "";
            identifier = identifier.trim();

            String password = payload.get("password");
            String requestedUniversity = payload.getOrDefault("university", "");
            if ("null".equals(requestedUniversity)) requestedUniversity = "";
            requestedUniversity = requestedUniversity.trim();

            if (identifier.isBlank() || password == null || password.isBlank()) {
                sendJson(exchange, "{\"error\":\"Username/email and password are required.\"}", 400);
                return;
            }

            SessionUser authenticated = authenticateUser(identifier, password, requestedUniversity);
            if (authenticated == null) {
                sendJson(exchange, "{\"error\":\"Invalid credentials or university scope.\"}", 401);
                return;
            }

            String previousToken = getSessionToken(exchange);
            if (previousToken != null) {
                SESSIONS.remove(previousToken);
            }
            SESSIONS.entrySet().removeIf(entry -> entry.getValue().isExpired());

            User domainUser = authenticated.toDomainUser();
            domainUser.displayDashboardAccess();

            String token = UUID.randomUUID().toString();
            SESSIONS.put(token, authenticated);

            String cookieValue = COOKIE_NAME + "=" + token + "; Path=/; HttpOnly; SameSite=Lax"
                + (isHttpsRequest(exchange) ? "; Secure" : "");
            exchange.getResponseHeaders().add("Set-Cookie", cookieValue);

            String json = "{"
                + "\"id\":" + authenticated.id + ","
                + "\"username\":" + Json.quote(authenticated.username) + ","
                + "\"fullName\":" + Json.quote(authenticated.fullName) + ","
                + "\"role\":" + Json.quote(authenticated.role) + ","
                + "\"university\":" + Json.quote(authenticated.university) + ","
                + "\"department\":" + Json.quote(authenticated.department) + ","
                + "\"dashboardPage\":" + Json.quote(domainUser.getDashboardPage())
                + "}";
            sendJson(exchange, json, 200);
        }

        private SessionUser authenticateUser(String identifier, String password, String requestedUniversity) {
            String sql = "SELECT id, username, email, full_name, role, department, university, password_hash "
                + "FROM users WHERE username = ? OR LOWER(email) = LOWER(?) LIMIT 1";
            try (Connection conn = DBConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, identifier);
                ps.setString(2, identifier);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String storedHash = rs.getString("password_hash");
                        if (!HashUtil.verifyPassword(password, storedHash)) {
                            return null;
                        }
                        String role = normalizeRole(rs.getString("role"));
                        if (role == null) return null;

                        String dbUniversity = rs.getString("university");
                        if (dbUniversity == null || dbUniversity.isBlank()) {
                            return null;
                        }
                        if (!requestedUniversity.isEmpty() && !dbUniversity.equalsIgnoreCase(requestedUniversity)) {
                            return null;
                        }

                        return new SessionUser(
                            rs.getInt("id"),
                            rs.getString("username"),
                            rs.getString("email"),
                            rs.getString("full_name"),
                            role,
                            rs.getString("department"),
                            dbUniversity
                        );
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            return null;
        }
    }

    static class MeHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, "{\"error\":\"Method not allowed\"}", 405);
                return;
            }

            SessionUser user = getSessionUser(exchange);
            if (user == null) {
                sendJson(exchange, "{\"error\":\"Not authenticated\"}", 401);
                return;
            }

            String json = "{"
                + "\"id\":" + user.id + ","
                + "\"username\":" + Json.quote(user.username) + ","
                + "\"fullName\":" + Json.quote(user.fullName) + ","
                + "\"role\":" + Json.quote(user.role) + ","
                + "\"university\":" + Json.quote(user.university) + ","
                + "\"department\":" + Json.quote(user.department)
                + "}";
            sendJson(exchange, json, 200);
        }
    }

    static class LogoutHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            String method = exchange.getRequestMethod();
            if (!"POST".equalsIgnoreCase(method) && !"GET".equalsIgnoreCase(method)) {
                sendJson(exchange, "{\"error\":\"Method not allowed\"}", 405);
                return;
            }

            String token = getSessionToken(exchange);
            if (token != null) SESSIONS.remove(token);
            exchange.getResponseHeaders().add(
                "Set-Cookie",
                COOKIE_NAME + "=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax"
                    + (isHttpsRequest(exchange) ? "; Secure" : "")
            );
            sendJson(exchange, "{}", 200);
        }
    }

    // =========================================================================
    // 3. PER-UNIVERSITY LEDGER, CHAIN VERIFICATION, PUBLIC TRACKING & DASHBOARD
    // =========================================================================
    private static void ensureGenesisBlock(Connection conn, UniversityCatalog.University university)
            throws SQLException {
        String checkSql = "SELECT 1 FROM ledger_blocks WHERE university = ? AND seq_no = 1 LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
            ps.setString(1, university.getName());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return;
            }
        }
        String genesisRef = "GENESIS-" + university.getShortName().toUpperCase(Locale.ROOT) + "-000";
        String genesisHash = HashUtil.applySha256("GENESIS|" + university.getName());
        String insertSql = "INSERT IGNORE INTO ledger_blocks "
            + "(seq_no, request_id, reference_no, university, department, category, amount, documents_root_hash, prev_hash, entry_hash, sealed_by_admin_id, recorded_at) "
            + "VALUES (1, NULL, ?, ?, 'Universal Administration', 'Capital Outlay', 0.00, NULL, ?, ?, NULL, NOW())";
        try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
            ps.setString(1, genesisRef);
            ps.setString(2, university.getName());
            ps.setString(3, Block.GENESIS_PREV_HASH);
            ps.setString(4, genesisHash);
            ps.executeUpdate();
        }
    }

    static class LedgerHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, "Method not allowed.", 405);
                return;
            }

            String path = exchange.getRequestURI().getPath();
            boolean verifyOnly = "/api/ledger/verify".equals(path);
            if (!"/api/ledger".equals(path) && !verifyOnly) {
                sendError(exchange, "Not found.", 404);
                return;
            }

            SessionUser viewer = getSessionUser(exchange);
            boolean authenticated = (viewer != null);
            String requestedUni = extractQueryParam(exchange.getRequestURI().getRawQuery(), "university");
            UniversityCatalog.University university = authenticated
                ? UniversityCatalog.findOrDefault(viewer.university)
                : UniversityCatalog.findOrDefault(requestedUni);
            String targetUniversity = university.getName();

            String sql = "SELECT l.seq_no, l.reference_no, l.university, l.department, l.category, l.amount, "
                       + "l.documents_root_hash, l.prev_hash, l.entry_hash, l.recorded_at, "
                       + "COALESCE(r.project_title, 'Initial Genesis Envelope') AS project_title "
                       + "FROM ledger_blocks l "
                       + "LEFT JOIN fund_requests r ON l.request_id = r.id "
                       + "WHERE l.university = ? "
                       + "ORDER BY l.seq_no ASC";

            List<String> blockJsonRows = new ArrayList<>();
            boolean allValid = true;
            Integer brokenAtSeqNo = null;
            int totalBlocks = 0;
            Block previousBlock = null;

            try (Connection conn = DBConnection.getConnection()) {
                ensureGenesisBlock(conn, university);

                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, targetUniversity);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            totalBlocks++;
                            int seq = rs.getInt("seq_no");
                            String ref = rs.getString("reference_no");
                            String dept = rs.getString("department");
                            String cat = rs.getString("category");
                            BigDecimal amountDec = rs.getBigDecimal("amount");
                            double amount = amountDec.doubleValue();
                            String docsRootHash = rs.getString("documents_root_hash");
                            String prevHash = rs.getString("prev_hash");
                            String entryHash = rs.getString("entry_hash");
                            Timestamp ts = rs.getTimestamp("recorded_at");
                            LocalDateTime recordedAtLdt = ts != null ? ts.toLocalDateTime() : null;
                            String recordedAtStr = ts != null ? ts.toInstant().toString() : "";

                            Block current = new Block(seq, ref, dept, cat, amount, prevHash, entryHash, recordedAtLdt);
                            boolean linkValid = current.linksTo(previousBlock);
                            boolean hashValid = (seq == 1)
                                ? (entryHash != null && entryHash.matches("(?i)[0-9a-f]{64}"))
                                : current.isHashValid();
                            boolean chainValid = linkValid && hashValid;

                            if (!chainValid && allValid) {
                                allValid = false;
                                brokenAtSeqNo = seq;
                            }
                            previousBlock = current;

                            if (!verifyOnly) {
                                String type = (seq == 1) ? "ALLOCATION" : "DISBURSEMENT";
                                blockJsonRows.add("{"
                                    + "\"seqNo\":" + seq + ","
                                    + "\"entryType\":" + Json.quote(type) + ","
                                    + "\"referenceNo\":" + Json.quote(ref) + ","
                                    + "\"university\":" + Json.quote(targetUniversity) + ","
                                    + "\"department\":" + Json.quote(dept) + ","
                                    + "\"category\":" + Json.quote(cat) + ","
                                    + "\"projectTitle\":" + Json.quote(rs.getString("project_title")) + ","
                                    + "\"amount\":" + amountDec.toPlainString() + ","
                                    + "\"documentsRootHash\":" + (docsRootHash == null ? "null" : Json.quote(docsRootHash)) + ","
                                    + "\"prevHash\":" + Json.quote(prevHash) + ","
                                    + "\"entryHash\":" + Json.quote(entryHash) + ","
                                    + "\"recordedAt\":" + Json.quote(recordedAtStr) + ","
                                    + "\"chainValid\":" + linkValid + ","
                                    + "\"hashValid\":" + hashValid
                                    + "}");
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error: " + e.getMessage(), 500);
                return;
            }

            if (verifyOnly) {
                String message = allValid
                    ? targetUniversity + " chain and block hashes verified (" + totalBlocks + " blocks)."
                    : "Integrity mismatch detected in " + targetUniversity + " at block #" + brokenAtSeqNo + ".";
                String verifyJson = "{"
                    + "\"university\":" + Json.quote(targetUniversity) + ","
                    + "\"valid\":" + allValid + ","
                    + "\"totalBlocks\":" + totalBlocks + ","
                    + "\"brokenAtSeqNo\":" + (brokenAtSeqNo == null ? "null" : brokenAtSeqNo) + ","
                    + "\"message\":" + Json.quote(message)
                    + "}";
                sendJson(exchange, verifyJson, 200);
                return;
            }

            String scopeJson = "{"
                + "\"authenticated\":" + authenticated + ","
                + "\"role\":" + Json.quote(authenticated ? viewer.role : "PUBLIC") + ","
                + "\"university\":" + Json.quote(targetUniversity) + ","
                + "\"department\":" + Json.quote(authenticated ? viewer.department : "") + ","
                + "\"fullName\":" + Json.quote(authenticated ? viewer.fullName : "")
                + "}";

            String responseJson = "{"
                + "\"scope\":" + scopeJson + ","
                + "\"universityTheme\":" + university.themeToJson() + ","
                + "\"chainVerified\":" + allValid + ","
                + "\"entries\":[" + String.join(",", blockJsonRows) + "]"
                + "}";
            sendJson(exchange, responseJson, 200);
        }
    }

    static class TrackingHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, "Method not allowed.", 405);
                return;
            }
            String ref = extractQueryParam(exchange.getRequestURI().getRawQuery(), "ref");
            if (ref == null || ref.isBlank()) {
                ref = extractQueryParam(exchange.getRequestURI().getRawQuery(), "referenceNo");
            }
            try (Connection conn = DBConnection.getConnection()) {
                String json = RequestService.trackByReferenceJson(conn, ref);
                if (json == null) {
                    sendError(exchange, "Request not found.", 404);
                    return;
                }
                sendJson(exchange, json, 200);
            } catch (IllegalArgumentException e) {
                sendError(exchange, e.getMessage(), 400);
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error. Check the Java terminal.", 500);
            }
        }
    }

    static class DashboardHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, "Method not allowed.", 405);
                return;
            }

            SessionUser viewer = getSessionUser(exchange);
            boolean authenticated = (viewer != null);
            String role = authenticated ? viewer.role : "PUBLIC";
            String department = authenticated ? viewer.department : "";
            String fullName = authenticated ? viewer.fullName : "";

            String requestedUni = extractQueryParam(exchange.getRequestURI().getRawQuery(), "university");
            UniversityCatalog.University university = authenticated
                ? UniversityCatalog.findOrDefault(viewer.university)
                : UniversityCatalog.findOrDefault(requestedUni);
            String targetUniversity = university.getName();

            boolean isDepartmentPov = "DEPARTMENT".equals(role);
            boolean readOnly = !authenticated || "STUDENT".equals(role);

            BigDecimal universityTotal = null;
            BigDecimal totalAllocated = BigDecimal.ZERO;
            BigDecimal totalDisbursed = BigDecimal.ZERO;
            BigDecimal personnel = BigDecimal.ZERO;
            BigDecimal mooe = BigDecimal.ZERO;
            BigDecimal capital = BigDecimal.ZERO;
            int budgetCount = 0;
            int approvedCount = 0;
            int submittedCount = 0;
            int verifiedCount = 0;
            int returnedCount = 0;
            int suspendedCount = 0;
            List<String> recent = new ArrayList<>();
            String notice = "";

            try (Connection conn = DBConnection.getConnection()) {
                if (isDepartmentPov) {
                    List<FundAllocation> deptAllocations = FundAllocation.findByDepartment(conn, targetUniversity, department);
                    for (FundAllocation item : deptAllocations) {
                        budgetCount++;
                        BigDecimal alloc = item.getAllocated();
                        BigDecimal disp = item.getDisbursed();
                        totalAllocated = totalAllocated.add(alloc);
                        totalDisbursed = totalDisbursed.add(disp);
                        if ("Personnel Services".equalsIgnoreCase(item.getCategory())) personnel = personnel.add(alloc);
                        else if ("MOOE".equalsIgnoreCase(item.getCategory())) mooe = mooe.add(alloc);
                        else if ("Capital Outlay".equalsIgnoreCase(item.getCategory())) capital = capital.add(alloc);
                    }
                    universityTotal = totalAllocated;

                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT COUNT(*) AS cnt FROM ledger_blocks WHERE seq_no > 1 AND university = ? AND department = ?")) {
                        ps.setString(1, targetUniversity);
                        ps.setString(2, department);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) approvedCount = rs.getInt("cnt");
                        }
                    }

                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT status, COUNT(*) AS cnt FROM fund_requests "
                            + "WHERE university = ? AND department = ? GROUP BY status")) {
                        ps.setString(1, targetUniversity);
                        ps.setString(2, department);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String st = rs.getString("status");
                                int cnt = rs.getInt("cnt");
                                if ("SUBMITTED".equals(st)) submittedCount = cnt;
                                else if ("VERIFIED".equals(st)) verifiedCount = cnt;
                                else if ("REVISION_REQUIRED".equals(st)) returnedCount = cnt;
                                else if ("SUSPENDED".equals(st)) suspendedCount = cnt;
                            }
                        }
                    }

                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT reference_no, department, project_title, category, amount, status "
                            + "FROM fund_requests WHERE university = ? AND department = ? "
                            + "ORDER BY updated_at DESC, id DESC LIMIT 12")) {
                        ps.setString(1, targetUniversity);
                        ps.setString(2, department);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                recent.add(txRowJson(rs));
                            }
                        }
                    }

                    if (budgetCount == 0 && recent.isEmpty()) {
                        notice = "No department allocations or requests recorded yet for " + department + " (" + targetUniversity + ").";
                    }
                } else {
                    universityTotal = BudgetService.ceiling(conn, targetUniversity);
                    Integer latestYear = BudgetService.findLatestFiscalYear(conn, targetUniversity);

                    if (latestYear != null) {
                        try (PreparedStatement ps = conn.prepareStatement(
                                "SELECT category, total_budget FROM budget_envelopes "
                                + "WHERE fiscal_year = ? AND university = ?")) {
                            ps.setInt(1, latestYear);
                            ps.setString(2, targetUniversity);
                            try (ResultSet rs = ps.executeQuery()) {
                                while (rs.next()) {
                                    budgetCount++;
                                    String cat = rs.getString("category");
                                    BigDecimal amt = rs.getBigDecimal("total_budget");
                                    totalAllocated = totalAllocated.add(amt);
                                    if ("Personnel Services".equalsIgnoreCase(cat)) personnel = personnel.add(amt);
                                    else if ("MOOE".equalsIgnoreCase(cat)) mooe = mooe.add(amt);
                                    else if ("Capital Outlay".equalsIgnoreCase(cat)) capital = capital.add(amt);
                                }
                            }
                        }
                    }

                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT COALESCE(SUM(amount), 0) AS total, COUNT(*) AS cnt "
                            + "FROM ledger_blocks WHERE seq_no > 1 AND university = ?")) {
                        ps.setString(1, targetUniversity);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                totalDisbursed = rs.getBigDecimal("total");
                                approvedCount = rs.getInt("cnt");
                            }
                        }
                    }

                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT status, COUNT(*) AS cnt FROM fund_requests "
                            + "WHERE university = ? GROUP BY status")) {
                        ps.setString(1, targetUniversity);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String st = rs.getString("status");
                                int cnt = rs.getInt("cnt");
                                if ("SUBMITTED".equals(st)) submittedCount = cnt;
                                else if ("VERIFIED".equals(st)) verifiedCount = cnt;
                                else if ("REVISION_REQUIRED".equals(st)) returnedCount = cnt;
                                else if ("SUSPENDED".equals(st)) suspendedCount = cnt;
                            }
                        }
                    }

                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT reference_no, department, project_title, category, amount, status "
                            + "FROM fund_requests WHERE university = ? "
                            + "ORDER BY updated_at DESC, id DESC LIMIT 12")) {
                        ps.setString(1, targetUniversity);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                recent.add(txRowJson(rs));
                            }
                        }
                    }

                    if (budgetCount == 0 && recent.isEmpty()) {
                        notice = "No budget envelopes or transactions recorded yet for " + targetUniversity + ".";
                    }
                }
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error: " + e.getMessage(), 500);
                return;
            }

            BigDecimal remaining = totalAllocated.subtract(totalDisbursed);
            if (remaining.signum() < 0) remaining = BigDecimal.ZERO;
            int pendingCount = submittedCount + verifiedCount + returnedCount + suspendedCount;

            String scopeJson = "{"
                + "\"authenticated\":" + authenticated + ","
                + "\"role\":" + Json.quote(role) + ","
                + "\"university\":" + Json.quote(targetUniversity) + ","
                + "\"department\":" + Json.quote(department) + ","
                + "\"fullName\":" + Json.quote(fullName) + ","
                + "\"readOnly\":" + readOnly + ","
                + "\"povMode\":" + Json.quote(role)
                + "}";

            String roleMetricsJson = "{"
                + "\"submittedCount\":" + submittedCount + ","
                + "\"verifiedCount\":" + verifiedCount + ","
                + "\"returnedCount\":" + returnedCount + ","
                + "\"suspendedCount\":" + suspendedCount
                + "}";

            String jsonResponse = "{"
                + "\"scope\":" + scopeJson + ","
                + "\"universityTheme\":" + university.themeToJson() + ","
                + "\"roleMetrics\":" + roleMetricsJson + ","
                + "\"universityTotal\":" + (universityTotal == null ? "null" : universityTotal.toPlainString()) + ","
                + "\"totalAllocated\":" + totalAllocated.toPlainString() + ","
                + "\"totalDisbursed\":" + totalDisbursed.toPlainString() + ","
                + "\"totalRemaining\":" + remaining.toPlainString() + ","
                + "\"budgetCount\":" + budgetCount + ","
                + "\"approvedCount\":" + approvedCount + ","
                + "\"pendingCount\":" + pendingCount + ","
                + "\"notice\":" + Json.quote(notice) + ","
                + "\"categories\":{"
                + "\"Personnel Services\":" + personnel.toPlainString() + ","
                + "\"MOOE\":" + mooe.toPlainString() + ","
                + "\"Capital Outlay\":" + capital.toPlainString()
                + "},"
                + "\"recentTransactions\":[" + String.join(",", recent) + "]"
                + "}";

            sendJson(exchange, jsonResponse, 200);
        }

        private static String txRowJson(ResultSet rs) throws SQLException {
            String pageStatus = FundRequest.toPageStatus(rs.getString("status"));
            return "{"
                + "\"referenceNo\":" + Json.quote(rs.getString("reference_no")) + ","
                + "\"department\":" + Json.quote(rs.getString("department")) + ","
                + "\"projectTitle\":" + Json.quote(rs.getString("project_title")) + ","
                + "\"category\":" + Json.quote(rs.getString("category")) + ","
                + "\"amount\":" + rs.getBigDecimal("amount").toPlainString() + ","
                + "\"status\":" + Json.quote(pageStatus)
                + "}";
        }
    }

    // =========================================================================
    // 4. BUDGET MANAGEMENT (ENVELOPES & ALLOCATIONS - UNIVERSITY SCOPED)
    // =========================================================================
    static class BudgetHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            boolean isGetSummary = "/api/budgets".equals(path) && "GET".equalsIgnoreCase(method);
            boolean isPostChange = "/api/budgets/changes".equals(path) && "POST".equalsIgnoreCase(method);

            if (!isGetSummary && !isPostChange) {
                sendError(exchange, "This action is not available yet.", 404);
                return;
            }

            SessionUser viewer = getSessionUser(exchange);
            if (viewer == null) {
                sendError(exchange, "Not authenticated.", 401);
                return;
            }
            if (!"ADMIN".equals(viewer.role)) {
                sendError(exchange, "Administrator access required.", 403);
                return;
            }

            if (isPostChange) {
                if (!isSameOriginJson(exchange)) {
                    sendError(exchange, "Request blocked.", 403);
                    return;
                }
                try (Connection conn = DBConnection.getConnection()) {
                    Map<String, String> data = Json.parseObject(readBody(exchange));
                    BudgetService.applyChange(conn, data, viewer.id, viewer.university);
                    sendJson(exchange, "{\"message\":\"Budget change recorded.\"}", 200);
                } catch (IllegalArgumentException e) {
                    sendError(exchange, e.getMessage(), 400);
                } catch (SQLException e) {
                    e.printStackTrace();
                    sendError(exchange, "Database error. Check the Java terminal.", 500);
                }
                return;
            }

            try (Connection conn = DBConnection.getConnection()) {
                sendJson(exchange, BudgetService.summaryJson(conn, viewer.university), 200);
            } catch (IllegalArgumentException e) {
                sendError(exchange, e.getMessage(), 400);
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error. Check the Java terminal.", 500);
            }
        }
    }

    static class MyBudgetHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"/api/budgets/mine".equals(exchange.getRequestURI().getPath())
                    || !"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, "Not found.", 404);
                return;
            }
            SessionUser user = getSessionUser(exchange);
            if (user == null) {
                sendError(exchange, "Not authenticated.", 401);
                return;
            }
            if (!"DEPARTMENT".equals(user.role)) {
                sendError(exchange, "Access denied.", 403);
                return;
            }
            try (Connection conn = DBConnection.getConnection()) {
                List<String> balances = new ArrayList<>();
                for (FundAllocation item : FundAllocation.findByDepartment(conn, user.university, user.department)) {
                    balances.add(item.toJson());
                }
                sendJson(exchange, "{\"university\":" + Json.quote(user.university)
                    + ",\"department\":" + Json.quote(user.department)
                    + ",\"balances\":[" + String.join(",", balances) + "]}", 200);
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error. Check the Java terminal.", 500);
            }
        }
    }

    // =========================================================================
    // 5. REQUISITIONS WORKFLOW (SUBMIT, AUDIT, DECISION, RESUBMIT, TRACK)
    // =========================================================================
    static class RequestsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            enableCORS(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();

            if ("/api/requests/track".equals(path) && "GET".equalsIgnoreCase(method)) {
                new TrackingHandler().handle(exchange);
                return;
            }

            SessionUser user = getSessionUser(exchange);
            if (user == null) {
                sendError(exchange, "Not authenticated.", 401);
                return;
            }

            if ("POST".equalsIgnoreCase(method) && !isSameOriginJson(exchange)) {
                sendError(exchange, "Request blocked.", 403);
                return;
            }

            try {
                // 1. GET /api/requests (Staff only, scoped sa university ng user)
                if ("/api/requests".equals(path) && "GET".equalsIgnoreCase(method)) {
                    if (!Set.of("DEPARTMENT", "AUDITOR", "ADMIN").contains(user.role)) {
                        sendError(exchange, "Access denied.", 403);
                        return;
                    }
                    try (Connection conn = DBConnection.getConnection()) {
                        String department = "DEPARTMENT".equals(user.role) ? user.department : null;
                        sendJson(exchange, RequestService.listAsJson(conn, department, user.university), 200);
                    }
                    return;
                }

                // 2. POST /api/requests (Department Submit)
                if ("/api/requests".equals(path) && "POST".equalsIgnoreCase(method)) {
                    if (!"DEPARTMENT".equals(user.role)) {
                        sendError(exchange, "Only department accounts can submit requests.", 403);
                        return;
                    }
                    FundRequest request = new FundRequest(Json.parseObject(readBody(exchange)));
                    try (Connection conn = DBConnection.getConnection()) {
                        String referenceNo = RequestService.submit(conn, request, user.id, user.department, user.university);
                        sendJson(exchange, "{\"referenceNo\":" + Json.quote(referenceNo) + "}", 201);
                    }
                    return;
                }

                // 3. POST /api/requests/audit (Auditor Verify/Return/Suspend/Reject)
                if ("/api/requests/audit".equals(path) && "POST".equalsIgnoreCase(method)) {
                    if (!"AUDITOR".equals(user.role)) {
                        sendError(exchange, "Only auditors can review requests.", 403);
                        return;
                    }
                    Map<String, String> data = Json.parseObject(readBody(exchange));
                    try (Connection conn = DBConnection.getConnection()) {
                        RequestService.audit(conn, data, user.id, user.university);
                        sendJson(exchange, "{}", 200);
                    }
                    return;
                }

                // 4. POST /api/requests/decision (ADMIN APPROVAL & PER-UNIVERSITY BLOCKCHAIN SEALING)
                if ("/api/requests/decision".equals(path) && "POST".equalsIgnoreCase(method)) {
                    if (!"ADMIN".equals(user.role)) {
                        sendError(exchange, "Only administrators can approve or reject requests.", 403);
                        return;
                    }
                    Map<String, String> data = Json.parseObject(readBody(exchange));
                    try (Connection conn = DBConnection.getConnection()) {
                        Block sealed = handleAdminDecision(conn, data, user);
                        if (sealed != null) {
                            sendJson(exchange, "{\"blockNo\":" + sealed.getSeqNo()
                                + ",\"entryHash\":" + Json.quote(sealed.getEntryHash()) + "}", 200);
                        } else {
                            sendJson(exchange, "{}", 200);
                        }
                    }
                    return;
                }

                // 5. POST /api/requests/resubmit (Department Resubmit)
                if ("/api/requests/resubmit".equals(path) && "POST".equalsIgnoreCase(method)) {
                    if (!"DEPARTMENT".equals(user.role)) {
                        sendError(exchange, "Only department accounts can resubmit requests.", 403);
                        return;
                    }
                    Map<String, String> data = Json.parseObject(readBody(exchange));
                    try (Connection conn = DBConnection.getConnection()) {
                        String referenceNo = RequestService.resubmit(conn, data, user.id, user.department, user.university);
                        sendJson(exchange, "{\"referenceNo\":" + Json.quote(referenceNo) + "}", 200);
                    }
                    return;
                }

                sendError(exchange, "Action not found or method not allowed.", 404);

            } catch (RequestService.ConflictException e) {
                sendError(exchange, e.getMessage(), 409);
            } catch (IllegalArgumentException e) {
                sendError(exchange, e.getMessage(), 400);
            } catch (SQLException e) {
                e.printStackTrace();
                sendError(exchange, "Database error. Check the Java terminal.", 500);
            }
        }

        private Block handleAdminDecision(Connection conn, Map<String, String> data, SessionUser adminUser)
                throws SQLException {
            String referenceNo = data.getOrDefault("referenceNo",
                                 data.getOrDefault("reference",
                                 data.getOrDefault("ref", ""))).trim();

            String decision = data.getOrDefault("decision",
                              data.getOrDefault("action", "")).trim().toUpperCase();

            String remarks = data.getOrDefault("remarks", "").trim();

            if (referenceNo.isEmpty() || decision.isEmpty()) {
                throw new IllegalArgumentException("Reference number and decision are required.");
            }

            conn.setAutoCommit(false);
            try {
                int requestId;
                int revisionNo;
                String reqUniversity;
                String department;
                String category;
                BigDecimal amountDecimal;
                String currentStatus;
                String projectTitle;
                String recipient;
                String supplier;
                String quotationRef;
                String projectScope;
                String targetOutput;
                String notes;

                String selectSql = "SELECT id, revision_no, university, department, category, amount, status, "
                    + "project_title, recipient, intended_supplier, quotation_ref, project_scope, target_output, supporting_notes "
                    + "FROM fund_requests WHERE reference_no = ? FOR UPDATE";
                try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
                    ps.setString(1, referenceNo);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Request not found.");
                        requestId = rs.getInt("id");
                        revisionNo = rs.getInt("revision_no");
                        reqUniversity = rs.getString("university");
                        department = rs.getString("department");
                        category = rs.getString("category");
                        amountDecimal = rs.getBigDecimal("amount").setScale(2, RoundingMode.HALF_UP);
                        currentStatus = rs.getString("status");
                        projectTitle = rs.getString("project_title");
                        recipient = rs.getString("recipient");
                        supplier = rs.getString("intended_supplier");
                        quotationRef = rs.getString("quotation_ref");
                        projectScope = rs.getString("project_scope");
                        targetOutput = rs.getString("target_output");
                        notes = rs.getString("supporting_notes");
                    }
                }

                if (!adminUser.university.equalsIgnoreCase(reqUniversity)) {
                    throw new IllegalArgumentException("Access denied: request belongs to another university.");
                }

                String sentRevision = data.get("revisionNo");
                if (sentRevision != null && !sentRevision.equals(String.valueOf(revisionNo))) {
                    throw new RequestService.ConflictException("This request was changed. Reload the page.");
                }
                if (!"VERIFIED".equals(currentStatus)) {
                    throw new RequestService.ConflictException("Only auditor-verified requests can be approved by the admin.");
                }

                AdminOfficer admin = new AdminOfficer(adminUser.id, adminUser.email, adminUser.fullName, "Admin");
                Block sealedBlock = null;

                if ("REJECT".equals(decision)) {
                    if (remarks.isEmpty()) {
                        throw new IllegalArgumentException("Remarks are required when rejecting.");
                    }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE fund_requests SET status = 'REJECTED', admin_id = ?, admin_remarks = ?, approved_at = NOW() WHERE id = ?")) {
                        ps.setInt(1, adminUser.id);
                        ps.setString(2, remarks);
                        ps.setInt(3, requestId);
                        ps.executeUpdate();
                    }
                } else if ("APPROVE".equals(decision)) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT id FROM department_allocations WHERE department = ? FOR UPDATE")) {
                        ps.setString(1, department);
                        ps.executeQuery().close();
                    }
                    boolean covered = FundAllocation.findByDepartment(conn, reqUniversity, department).stream()
                        .anyMatch(item -> item.getCategory().equals(category) && item.canCover(amountDecimal));
                    if (!covered) {
                        throw new IllegalArgumentException("Amount exceeds the available balance.");
                    }

                    String signatureHash = admin.signApproval(referenceNo);
                    String documentsRootHash = FundRequest.computeDocumentHash(
                        referenceNo, revisionNo, department, category, amountDecimal,
                        projectTitle, recipient, supplier, quotationRef, projectScope, targetOutput, notes
                    );

                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE fund_requests SET status = 'APPROVED', admin_id = ?, admin_signature_hash = ?, admin_remarks = ?, approved_at = NOW() WHERE id = ?")) {
                        ps.setInt(1, adminUser.id);
                        ps.setString(2, signatureHash);
                        ps.setString(3, remarks);
                        ps.setInt(4, requestId);
                        ps.executeUpdate();
                    }

                    // Siguraduhing may Genesis block ang university na ito, tapos i-lock ang sariling chain niya
                    UniversityCatalog.University uniObj = UniversityCatalog.findOrDefault(reqUniversity);
                    ensureGenesisBlock(conn, uniObj);

                    int nextSeq = 2;
                    String prevHash = Block.GENESIS_PREV_HASH;
                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT seq_no, entry_hash FROM ledger_blocks WHERE university = ? ORDER BY seq_no DESC LIMIT 1 FOR UPDATE")) {
                        ps.setString(1, reqUniversity);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                nextSeq = rs.getInt("seq_no") + 1;
                                prevHash = rs.getString("entry_hash");
                            }
                        }
                    }

                    sealedBlock = new Block(nextSeq, referenceNo, department, category, amountDecimal.doubleValue(), prevHash);

                    String insertBlockSql = "INSERT INTO ledger_blocks "
                        + "(seq_no, request_id, reference_no, university, department, category, amount, documents_root_hash, prev_hash, entry_hash, sealed_by_admin_id, recorded_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
                    try (PreparedStatement ps = conn.prepareStatement(insertBlockSql)) {
                        ps.setInt(1, sealedBlock.getSeqNo());
                        ps.setInt(2, requestId);
                        ps.setString(3, referenceNo);
                        ps.setString(4, reqUniversity);
                        ps.setString(5, department);
                        ps.setString(6, category);
                        ps.setBigDecimal(7, amountDecimal);
                        ps.setString(8, documentsRootHash);
                        ps.setString(9, sealedBlock.getPrevHash());
                        ps.setString(10, sealedBlock.getEntryHash());
                        ps.setInt(11, adminUser.id);
                        ps.setTimestamp(12, Timestamp.valueOf(sealedBlock.getTimestamp()));
                        ps.executeUpdate();
                    }
                } else {
                    throw new IllegalArgumentException("Invalid admin decision: " + decision);
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO request_history (request_id, revision_no, actor_id, actor_role, action, remarks) VALUES (?, ?, ?, 'ADMIN', ?, ?)")) {
                    ps.setInt(1, requestId);
                    ps.setInt(2, revisionNo);
                    ps.setInt(3, adminUser.id);
                    ps.setString(4, decision);
                    ps.setString(5, remarks);
                    ps.executeUpdate();
                }

                conn.commit();
                return sealedBlock;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    // =========================================================================
    // UTILITY METHODS
    // =========================================================================
    private static String normalizeRole(String role) {
        if (role == null) return null;
        switch (role.trim().toUpperCase()) {
            case "ADMIN":
            case "ADMIN_OFFICER": return "ADMIN";
            case "AUDITOR": return "AUDITOR";
            case "DEPARTMENT":
            case "DEPARTMENT_HEAD": return "DEPARTMENT";
            case "STUDENT": return "STUDENT";
            default: return null;
        }
    }

    private static boolean isAllowedOrigin(HttpExchange exchange, String origin) {
        if (origin == null || origin.isBlank() || "null".equalsIgnoreCase(origin)) {
            return false;
        }
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (host != null && !host.isBlank()) {
            if (origin.equalsIgnoreCase("http://" + host) || origin.equalsIgnoreCase("https://" + host)) {
                return true;
            }
        }
        String configuredOrigin = System.getenv("ALLOWED_ORIGIN");
        return configuredOrigin != null && !configuredOrigin.isBlank()
            && origin.equalsIgnoreCase(configuredOrigin.trim());
    }

    private static boolean isHttpsRequest(HttpExchange exchange) {
        String proto = exchange.getRequestHeaders().getFirst("X-Forwarded-Proto");
        return proto != null && "https".equalsIgnoreCase(proto.trim());
    }

    private static boolean isSameOriginJson(HttpExchange exchange) {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase().startsWith("application/json")) {
            return false;
        }
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        return origin == null || isAllowedOrigin(exchange, origin);
    }

    private static String extractQueryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isBlank()) return null;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            String k = idx > 0 ? pair.substring(0, idx) : pair;
            if (key.equals(URLDecoder.decode(k, StandardCharsets.UTF_8))) {
                String v = idx > 0 ? pair.substring(idx + 1) : "";
                return URLDecoder.decode(v, StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static void sendError(HttpExchange exchange, String message, int status) throws IOException {
        sendJson(exchange, "{\"error\":" + Json.quote(message) + "}", status);
    }

    private static String getSessionToken(HttpExchange exchange) {
        List<String> cookies = exchange.getRequestHeaders().get("Cookie");
        if (cookies == null) return null;
        for (String header : cookies) {
            for (HttpCookie cookie : HttpCookie.parse(header.replace(";", ","))) {
                if (COOKIE_NAME.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }

    private static SessionUser getSessionUser(HttpExchange exchange) {
        String token = getSessionToken(exchange);
        if (token == null) return null;
        SessionUser user = SESSIONS.get(token);
        if (user == null) return null;
        if (user.isExpired()) {
            SESSIONS.remove(token);
            return null;
        }
        return user;
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void enableCORS(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (isAllowedOrigin(exchange, origin)) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            exchange.getResponseHeaders().set("Access-Control-Allow-Credentials", "true");
            exchange.getResponseHeaders().set("Vary", "Origin");
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization");
    }

    private static void sendJson(HttpExchange exchange, String responseText, int statusCode) throws IOException {
        sendText(exchange, responseText, statusCode, "application/json; charset=UTF-8");
    }

    private static void sendText(HttpExchange exchange, String responseText, int statusCode, String contentType) throws IOException {
        byte[] bytes = responseText.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}