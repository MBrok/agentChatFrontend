package de.brodb.chatfrontend.common;

/** No model key was supplied with a turn. Surfaces as 401 so the UI can re-prompt. */
public class MissingCredentialException extends RuntimeException {

    public MissingCredentialException() {
        super("Kein Modell-Key übermittelt");
    }
}
