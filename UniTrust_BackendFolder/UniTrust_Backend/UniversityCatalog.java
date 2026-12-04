import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class UniversityCatalog {
    public static final String DEFAULT_UNIVERSITY = "Batangas State University";

    public static final class University {
        private final String name;
        private final String shortName;
        private final String tagline;
        private final String accentPrimary;
        private final String accentDeep;
        private final String accentEmerald;
        private final String accentSoft;
        private final String accentDark;
        private final String goldAccent;
        private final String sidebarStart;
        private final String sidebarEnd;
        private final List<String> allowedDomains;

        public University(String name, String shortName, String tagline,
                          String accentPrimary, String accentDeep, String accentEmerald,
                          String accentSoft, String accentDark, String goldAccent,
                          String sidebarStart, String sidebarEnd, List<String> allowedDomains) {
            this.name = name;
            this.shortName = shortName;
            this.tagline = tagline;
            this.accentPrimary = accentPrimary;
            this.accentDeep = accentDeep;
            this.accentEmerald = accentEmerald;
            this.accentSoft = accentSoft;
            this.accentDark = accentDark;
            this.goldAccent = goldAccent;
            this.sidebarStart = sidebarStart;
            this.sidebarEnd = sidebarEnd;
            this.allowedDomains = Collections.unmodifiableList(allowedDomains);
        }

        public String getName() { return name; }
        public String getShortName() { return shortName; }
        public String getTagline() { return tagline; }
        public List<String> getAllowedDomains() { return allowedDomains; }

        public String themeToJson() {
            return "{"
                + "\"name\":" + Json.quote(name) + ","
                + "\"shortName\":" + Json.quote(shortName) + ","
                + "\"tagline\":" + Json.quote(tagline) + ","
                + "\"accentPrimary\":" + Json.quote(accentPrimary) + ","
                + "\"accentDeep\":" + Json.quote(accentDeep) + ","
                + "\"accentEmerald\":" + Json.quote(accentEmerald) + ","
                + "\"accentSoft\":" + Json.quote(accentSoft) + ","
                + "\"accentDark\":" + Json.quote(accentDark) + ","
                + "\"goldAccent\":" + Json.quote(goldAccent) + ","
                + "\"sidebarStart\":" + Json.quote(sidebarStart) + ","
                + "\"sidebarEnd\":" + Json.quote(sidebarEnd)
                + "}";
        }
    }

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
        "^[a-z0-9._%+-]{1,64}@[a-z0-9.-]+\\.[a-z]{2,15}$"
    );

    private static final Map<String, University> UNIVERSITIES = new LinkedHashMap<>();

    static {
        register("Batangas State University", "BatStateU",
            "The National Engineering University · Fiscal Portal",
            "#9b1c1c", "#6b1111", "#b91c1c", "#fdf2f2", "#f87171", "#d9a84e",
            "#4c0d0d", "#2c0707",
            List.of("batstate-u.edu.ph", "g.batstate-u.edu.ph"));

        register("University of Batangas", "UB",
            "Brahman Maroon & Gold · Fiscal Portal",
            "#7f1d1d", "#541111", "#b45309", "#fef2f2", "#fb7185", "#eab308",
            "#450a0a", "#260505",
            List.of("ub.edu.ph"));

        register("Lyceum of the Philippines University - Batangas", "LPU-B",
            "Veritas et Fortitudo · Fiscal Portal",
            "#881337", "#5c0b24", "#be123c", "#fff1f2", "#fb7185", "#d9a84e",
            "#4c0519", "#2a030e",
            List.of("lpubatangas.edu.ph"));

        register("De La Salle Lipa", "DLSL",
            "Lasallian Institutional Transparency Portal",
            "#166534", "#0d3d22", "#108e64", "#eaf5f0", "#47be94", "#cfa144",
            "#0e3320", "#082114",
            List.of("dlsl.edu.ph"));

        register("FAITH Colleges", "FAITH",
            "First Asia Institute of Technology & Humanities",
            "#1e3a8a", "#14265c", "#2563eb", "#eff6ff", "#60a5fa", "#eab308",
            "#102052", "#091333",
            List.of("firstasia.edu.ph"));

        register("Polytechnic University of the Philippines - Sto. Tomas", "PUP-ST",
            "Mula sa Iyo, Para sa Bayan · Fiscal Portal",
            "#7c1d26", "#521117", "#a82430", "#fdf2f4", "#f472b6", "#d9a84e",
            "#4a0e14", "#2b070b",
            List.of("pup.edu.ph", "iskolarngbayan.pup.edu.ph"));

        register("Colegio ng Lungsod ng Batangas", "CLB",
            "Batangas City Public Higher Education Portal",
            "#1d4ed8", "#143594", "#0284c7", "#eff6ff", "#60a5fa", "#eab308",
            "#0f2568", "#081640",
            List.of("clb.edu.ph"));

        register("Lipa City Colleges", "LCC",
            "Sapphire Academic Transparency Portal",
            "#1e40af", "#142b75", "#0ea5e9", "#f0f9ff", "#38bdf8", "#d9a84e",
            "#0f2261", "#08143b",
            List.of("lipacitycolleges.edu.ph"));

        register("Batangas Eastern Colleges", "BEC",
            "San Juan Heritage Fiscal Portal",
            "#0f766e", "#094a45", "#14b8a6", "#f0fdfa", "#2dd4bf", "#cfa144",
            "#0a3f3b", "#052623",
            List.of("bec.edu.ph"));

        register("Tanauan Institute", "TI",
            "Tanauan Academic Transparency Portal",
            "#3730a3", "#231e6e", "#4f46e5", "#eef2ff", "#818cf8", "#d9a84e",
            "#1e1a5e", "#110e3b",
            List.of("tanauaninstitute.edu.ph"));
    }

    private static void register(String name, String shortName, String tagline,
                                 String accentPrimary, String accentDeep, String accentEmerald,
                                 String accentSoft, String accentDark, String goldAccent,
                                 String sidebarStart, String sidebarEnd, List<String> domains) {
        List<String> normalized = new ArrayList<>();
        for (String d : domains) {
            normalized.add(d.toLowerCase(Locale.ROOT));
        }
        UNIVERSITIES.put(name, new University(
            name, shortName, tagline,
            accentPrimary, accentDeep, accentEmerald, accentSoft, accentDark, goldAccent,
            sidebarStart, sidebarEnd, normalized
        ));
    }

    private UniversityCatalog() {}

    public static University findByName(String name) {
        if (name == null) return null;
        return UNIVERSITIES.get(name.trim());
    }

    public static University findOrDefault(String name) {
        University uni = findByName(name);
        return uni != null ? uni : UNIVERSITIES.get(DEFAULT_UNIVERSITY);
    }

    public static boolean isValidEmailSyntax(String email) {
        if (email == null) return false;
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return normalized.length() <= 100 && EMAIL_PATTERN.matcher(normalized).matches();
    }

    public static String extractDomain(String email) {
        if (email == null) return "";
        int at = email.lastIndexOf('@');
        if (at < 0 || at == email.length() - 1) return "";
        return email.substring(at + 1).trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isAllowedEmailForUniversity(String universityName, String email) {
        University uni = findByName(universityName);
        if (uni == null || !isValidEmailSyntax(email)) return false;
        String domain = extractDomain(email);
        return uni.getAllowedDomains().contains(domain);
    }

    public static String toJson() {
        List<String> items = new ArrayList<>();
        for (University uni : UNIVERSITIES.values()) {
            List<String> quotedDomains = new ArrayList<>();
            for (String domain : uni.getAllowedDomains()) {
                quotedDomains.add(Json.quote(domain));
            }
            items.add("{"
                + "\"name\":" + Json.quote(uni.getName()) + ","
                + "\"shortName\":" + Json.quote(uni.getShortName()) + ","
                + "\"domains\":[" + String.join(",", quotedDomains) + "],"
                + "\"theme\":" + uni.themeToJson()
                + "}");
        }
        return "{\"universities\":[" + String.join(",", items) + "]}";
    }
}
