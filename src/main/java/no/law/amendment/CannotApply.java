package no.law.amendment;

/** A change that does not fit what is in the law. */
class CannotApply extends RuntimeException {
    CannotApply(String why) {
        super(why, null, false, false);
    }
}
