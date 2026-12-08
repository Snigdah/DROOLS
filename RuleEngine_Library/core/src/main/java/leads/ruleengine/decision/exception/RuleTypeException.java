package leads.ruleengine.decision.exception;

/**
 * A condition compares values of different kinds (4.5.6), e.g. a number with a text, a true/false field with a
 * number, or uses an operator the kind does not support ({@code >} on a text). Thrown at save, preview and
 * activation, so the admin API answers HTTP 400 with the message.
 *
 * <p>A subclass of {@link RuleCompilationException}, so every existing handler treats it the same. At startup
 * (and on a full reload or a group rename) an ACTIVE rule stored before 4.5.6 that breaks these rules is NOT
 * rejected: it is logged as a WARN and its DRL is generated as before, so an upgrade never stops a service.</p>
 *
 * @author K M Farhat Snigdah
 * @since 4.5.6
 */
public class RuleTypeException extends RuleCompilationException {

    public RuleTypeException(String message) {
        super(message);
    }
}
