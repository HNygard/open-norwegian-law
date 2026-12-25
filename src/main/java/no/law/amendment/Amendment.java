package no.law.amendment;

import no.law.text.Block;
import no.law.text.Provision;
import no.law.text.Unit;

import java.util.List;

/** One change of one law, with the new text. */
public class Amendment {
    /** "I", "II" ... in the announcement. Null when it has no parts. */
    public final String part;
    /** The law that is changed: "LOV-1981-03-13-6" */
    public final String lawId;
    public final Operation operation;
    public final String instruction;
    /**
     * From a list of whole §§ ("skal følgende bestemmelser lyde:"), which does not say whether the § is new.
     */
    public final boolean listed;

    /** Where in the announced law the change is made, when that is a law with §§ of its own: "§ 44/nr 1" */
    public final List<Place> madeIn;

    // One of these has the new text of a replace or insert
    /** For a § */
    public Provision provision;
    /** For a chapter, or a part of one: its heading and everything in it. */
    public List<Block> blocks;
    /** For everything smaller, and for headings */
    public Unit unit;

    Amendment(String part, String lawId, Operation operation, String instruction, boolean listed, List<Place> madeIn) {
        this.part = part;
        this.lawId = lawId;
        this.operation = operation;
        this.instruction = instruction;
        this.listed = listed;
        this.madeIn = madeIn;
    }

    public boolean hasNewText() {
        return operation.action == Operation.Action.REPLACE || operation.action == Operation.Action.INSERT;
    }

    @Override
    public String toString() {
        return lawId + ": " + operation;
    }
}
