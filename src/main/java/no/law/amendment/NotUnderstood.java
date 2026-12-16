package no.law.amendment;

/** A word or a combination the rules do not know. Never guess: the line is then unknown. */
class NotUnderstood extends RuntimeException {
    NotUnderstood(String what) {
        super(what, null, false, false);
    }
}
