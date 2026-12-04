import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Set;

// Laman at validation ng isang bagong fund request.
public class FundRequest {
    private static final Set<String> CATEGORIES = Set.of("Personnel Services", "MOOE", "Capital Outlay");

    private final String projectTitle;
    private final String recipient;
    private final String category;
    private final BigDecimal amount;
    private final String supplier;
    private final String quotationRef;
    private final String projectScope;
    private final String targetOutput;
    private final String notes;

    // Nagtatapon ng IllegalArgumentException na may mensaheng puwedeng ipakita sa user.
    public FundRequest(Map<String, String> data) {
        projectTitle = text(data, "projectTitle", "Project title", 200, true);
        recipient = text(data, "recipient", "Recipient", 200, true);
        category = text(data, "category", "Category", 50, true);
        supplier = text(data, "supplier", "Supplier", 200, true);
        quotationRef = text(data, "quotationRef", "Quotation reference", 200, true);
        projectScope = text(data, "projectScope", "Project scope", 1000, true);
        targetOutput = text(data, "targetOutput", "Target output", 1000, true);
        notes = text(data, "notes", "Supporting notes", 1000, false);

        if (!CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Invalid category.");
        }
        String rawAmount = data.getOrDefault("amount", "").trim();
        if (!rawAmount.matches("\\d{1,11}(\\.\\d{1,2})?") || new BigDecimal(rawAmount).signum() <= 0) {
            throw new IllegalArgumentException("Enter a valid amount with up to two decimal places.");
        }
        amount = new BigDecimal(rawAmount).setScale(2, RoundingMode.HALF_UP);
    }

    private static String text(Map<String, String> data, String key, String label, int max, boolean required) {
        String value = data.getOrDefault(key, "").trim();
        if (required && value.isEmpty()) throw new IllegalArgumentException(label + " is required.");
        if (value.length() > max) throw new IllegalArgumentException(label + " is too long.");
        return value;
    }

    // Ang pangalan sa database ay REVISION_REQUIRED; RETURNED ang gamit ng web pages.
    public static String toPageStatus(String databaseStatus) {
        return "REVISION_REQUIRED".equals(databaseStatus) ? "RETURNED" : databaseStatus;
    }

    public String computeDocumentHash(String referenceNo, int revisionNo, String department) {
        return computeDocumentHash(
            referenceNo, revisionNo, department, category, amount,
            projectTitle, recipient, supplier, quotationRef, projectScope, targetOutput, notes
        );
    }

    public static String computeDocumentHash(
            String referenceNo, int revisionNo, String department, String category, BigDecimal amount,
            String projectTitle, String recipient, String supplier, String quotationRef,
            String projectScope, String targetOutput, String notes) {
        String normalizedAmount = (amount == null ? BigDecimal.ZERO : amount)
            .setScale(2, RoundingMode.HALF_UP)
            .toPlainString();
        String payload = String.join("|",
            safe(referenceNo),
            String.valueOf(revisionNo),
            safe(department),
            safe(category),
            normalizedAmount,
            safe(projectTitle),
            safe(recipient),
            safe(supplier),
            safe(quotationRef),
            safe(projectScope),
            safe(targetOutput),
            safe(notes)
        );
        return HashUtil.applySha256(payload);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public String getProjectTitle() { return projectTitle; }
    public String getRecipient() { return recipient; }
    public String getCategory() { return category; }
    public BigDecimal getAmount() { return amount; }
    public String getSupplier() { return supplier; }
    public String getQuotationRef() { return quotationRef; }
    public String getProjectScope() { return projectScope; }
    public String getTargetOutput() { return targetOutput; }
    public String getNotes() { return notes; }
}
