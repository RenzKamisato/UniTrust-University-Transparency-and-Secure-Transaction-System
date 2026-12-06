public class Student extends User {
    public Student(int id, String email, String fullName, String department) {
        super(id, email, fullName, "STUDENT", department);
    }

    public Student(int id, String email, String fullName, String department, String university) {
        super(id, email, fullName, "STUDENT", department, university);
    }

    @Override
    public void displayDashboardAccess() {
        System.out.println("Access: Student Public Oversight Portal (" + getUniversity() + ")");
    }

    @Override
    public String getDashboardPage() {
        return "dashboard.html";
    }
}