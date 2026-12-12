package pt.klx.learninghub.shared.security;

/** The four application roles. A session carries exactly one (FD §2.15, ADR-03). */
public enum AppRole {
    EMPLOYEE, MANAGER, TRAINING, FINANCE
}
