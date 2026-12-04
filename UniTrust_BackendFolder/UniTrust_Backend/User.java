public abstract class User {
    // Encapsulation: private attributes
    private final int id;
    private final String email;
    private final String fullName;
    private final String role;
    private final String department;
    private final String university;

    public User(int id, String email, String fullName, String role, String department) {
        this(id, email, fullName, role, department, "");
    }

    public User(int id, String email, String fullName, String role, String department, String university) {
        this.id = id;
        this.email = email;
        this.fullName = fullName;
        this.role = role;
        this.department = department;
        this.university = university == null ? "" : university;
    }

    public int getId() { return id; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public String getRole() { return role; }
    public String getDepartment() { return department; }
    public String getUniversity() { return university; }

    
    public abstract void displayDashboardAccess();

    public abstract String getDashboardPage();

    public static User fromRole(int id, String email, String fullName, String normalizedRole, String department) {
        return fromRole(id, email, fullName, normalizedRole, department, "");
    }

    public static User fromRole(int id, String email, String fullName, String normalizedRole,
                                String department, String university) {
        if (normalizedRole == null) {
            throw new IllegalArgumentException("User role is required.");
        }
        switch (normalizedRole.trim().toUpperCase()) {
            case "ADMIN":
            case "ADMIN_OFFICER":
                return new AdminOfficer(id, email, fullName, department);
            case "AUDITOR":
                return new Auditor(id, email, fullName, department);
            case "DEPARTMENT":
            case "DEPARTMENT_HEAD":
                return new DepartmentHead(id, email, fullName, department);
            case "STUDENT":
                return new Student(id, email, fullName, department, university);
            default:
                throw new IllegalArgumentException("Unsupported user role: " + normalizedRole);
        }
    }
}
