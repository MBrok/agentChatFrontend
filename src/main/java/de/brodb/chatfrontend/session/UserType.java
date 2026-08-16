package de.brodb.chatfrontend.session;

/**
 * The two session types (PLAN.md §13).
 *
 * <p>A conversation pins one on its first turn. Anonymous is deliberately not a
 * value here: it is the absence of a session, not a third kind of user.
 */
public enum UserType {
    ENDKUNDE,
    MITARBEITER
}
