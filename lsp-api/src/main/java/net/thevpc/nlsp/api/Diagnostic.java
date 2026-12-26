package net.thevpc.nlsp.api;

import java.util.Objects;

public record Diagnostic(Range range, DiagnosticSeverity severity, String code, String source, String message) {

    public Diagnostic {
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
    }

    public static Diagnostic error(Range range, String code, String message) {
        return new Diagnostic(range, DiagnosticSeverity.ERROR, code, "nlsp", message);
    }

    public static Diagnostic warning(Range range, String code, String message) {
        return new Diagnostic(range, DiagnosticSeverity.WARNING, code, "nlsp", message);
    }

    public static Diagnostic info(Range range, String code, String message) {
        return new Diagnostic(range, DiagnosticSeverity.INFORMATION, code, "nlsp", message);
    }

    public static Diagnostic hint(Range range, String code, String message) {
        return new Diagnostic(range, DiagnosticSeverity.HINT, code, "nlsp", message);
    }
}
