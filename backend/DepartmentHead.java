public class DepartmentHead extends User {
    public DepartmentHead(int id, String email, String fullName, String department) {
        super(id, email, fullName, "DEPARTMENT_HEAD", department);
    }

    public boolean canSubmitForDepartment(String targetDepartment) {
        return getDepartment() != null && getDepartment().equals(targetDepartment);
    }

    @Override
    public void displayDashboardAccess() {
        System.out.println("Access: Request Submission Portal (" + getDepartment() + ")");
    }

    @Override
    public String getDashboardPage() {
        return "request.html";
    }
}
