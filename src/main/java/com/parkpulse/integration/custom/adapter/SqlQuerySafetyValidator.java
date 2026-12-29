package com.parkpulse.integration.custom.adapter;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Validador de segurança para garantir que consultas SQL customizadas sejam estritamente somente leitura. */
public final class SqlQuerySafetyValidator {

    private static final Pattern LINE_COMMENT = Pattern.compile("--[^\\r\\n]*");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern STRING_LITERAL = Pattern.compile("'(?:''|[^'])*'");
    private static final Pattern WORD_PATTERN = Pattern.compile("\\b([A-Z_]+)\\b");
    private static final Set<String> FORBIDDEN_KEYWORDS = Set.of(
            "INSERT", "UPDATE", "DELETE", "DROP", "ALTER", "TRUNCATE",
            "CREATE", "GRANT", "REVOKE", "EXEC", "EXECUTE", "MERGE", "CALL", "INTO");

    private SqlQuerySafetyValidator() {
    }

    /** Valida a query SQL e retorna a string limpa ou lança {@link IllegalArgumentException}. */
    public static String validateReadOnlyQuery(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL query must not be blank");
        }
        String trimmed = sql.trim();
        String withoutComments = BLOCK_COMMENT.matcher(LINE_COMMENT.matcher(trimmed).replaceAll(" ")).replaceAll(" ");
        String withoutLiterals = STRING_LITERAL.matcher(withoutComments).replaceAll("''");

        if (withoutLiterals.contains(";")) {
            throw new IllegalArgumentException("Multiple SQL statements or semicolons are not allowed");
        }

        String upper = withoutLiterals.trim().toUpperCase(Locale.ROOT);
        if (!upper.startsWith("SELECT") && !upper.startsWith("WITH")) {
            throw new IllegalArgumentException("Only SELECT or WITH read-only SQL queries are allowed");
        }

        var matcher = WORD_PATTERN.matcher(upper);
        while (matcher.find()) {
            String token = matcher.group(1);
            if (FORBIDDEN_KEYWORDS.contains(token)) {
                throw new IllegalArgumentException("Forbidden SQL keyword in read-only query: " + token);
            }
        }
        return trimmed;
    }
}
