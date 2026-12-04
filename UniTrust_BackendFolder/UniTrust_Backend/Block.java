import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

public class Block {
    public static final String GENESIS_PREV_HASH =
        "0000000000000000000000000000000000000000000000000000000000000000";

    private final int seqNo;
    private final String referenceNo;
    private final String department;
    private final String category;
    private final double amount;
    private final String prevHash;
    private final String entryHash;
    private final LocalDateTime timestamp;

    // Constructor para sa pag-seal ng bagong block (exact second precision para tugma sa MySQL DATETIME/TIMESTAMP)
    public Block(int seqNo, String referenceNo, String department, String category, double amount, String prevHash) {
        this.seqNo = seqNo;
        this.referenceNo = safe(referenceNo);
        this.department = safe(department);
        this.category = safe(category);
        this.amount = amount;
        this.prevHash = safe(prevHash);
        this.timestamp = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        this.entryHash = calculateHash();
    }

    // Constructor para sa chain/hash verification mula sa database rows
    public Block(int seqNo, String referenceNo, String department, String category, double amount,
                 String prevHash, String entryHash, LocalDateTime timestamp) {
        this.seqNo = seqNo;
        this.referenceNo = safe(referenceNo);
        this.department = safe(department);
        this.category = safe(category);
        this.amount = amount;
        this.prevHash = safe(prevHash);
        this.timestamp = (timestamp == null)
            ? LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)
            : timestamp.truncatedTo(ChronoUnit.SECONDS);
        this.entryHash = (entryHash == null || entryHash.isBlank()) ? calculateHash() : entryHash;
    }

    public String calculateHash() {
        String normalizedAmount = BigDecimal.valueOf(amount)
            .setScale(2, RoundingMode.HALF_UP)
            .toPlainString();
        String dataToHash = String.join("|",
            prevHash,
            String.valueOf(seqNo),
            referenceNo,
            department,
            category,
            normalizedAmount,
            timestamp.toString()
        );
        return HashUtil.applySha256(dataToHash);
    }

    public boolean isHashValid() {
        return entryHash != null && entryHash.equalsIgnoreCase(calculateHash());
    }

    public boolean linksTo(Block previousBlock) {
        if (previousBlock == null) {
            return seqNo == 1 && GENESIS_PREV_HASH.equalsIgnoreCase(prevHash);
        }
        return seqNo == previousBlock.getSeqNo() + 1
            && prevHash != null
            && prevHash.equalsIgnoreCase(previousBlock.getEntryHash());
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    public int getSeqNo() { return seqNo; }
    public String getReferenceNo() { return referenceNo; }
    public String getDepartment() { return department; }
    public String getCategory() { return category; }
    public double getAmount() { return amount; }
    public String getPrevHash() { return prevHash; }
    public String getEntryHash() { return entryHash; }
    public LocalDateTime getTimestamp() { return timestamp; }
}
