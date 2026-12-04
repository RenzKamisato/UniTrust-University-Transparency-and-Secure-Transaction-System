public class AdminOfficer extends User {
    public AdminOfficer(int id, String email, String fullName, String department) {
        super(id, email, fullName, "ADMIN_OFFICER", department);
    }

    // Lumilikha ng cryptographic signature bago i-seal ang block
    public String signApproval(String referenceNo) {
        return HashUtil.applySha256(referenceNo + "_ADMIN_APPROVED_" + getId());
    }

    @Override
    public void displayDashboardAccess() {
        System.out.println("Access: Central Approval & Blockchain Sealing Console");
    }

    @Override
    public String getDashboardPage() {
        return "approval.html";
    }
}
