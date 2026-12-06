public class Auditor extends User {
    public Auditor(int id, String email, String fullName, String department) {
        super(id, email, fullName, "AUDITOR", department);
    }

    // Step 3 Anti-Corruption Verification Logic
    public boolean verifyDocuments(boolean isReceiptValid, boolean isInspectionPassed) {
        return isReceiptValid && isInspectionPassed;
    }

    @Override
    public void displayDashboardAccess() {
        System.out.println("Access: Audit & Document Verification Terminal");
    }

    @Override
    public String getDashboardPage() {
        return "auditor.html";
    }
}
