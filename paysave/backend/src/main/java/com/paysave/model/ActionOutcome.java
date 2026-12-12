package com.paysave.model;

public enum ActionOutcome {
    /** Action has been logged (intent) but has not executed/resolved yet. */
    SCHEDULED,
    /** Action executed and the payment was recovered / the message was delivered as intended. */
    SUCCESS,
    /** Action executed but did not recover the payment (e.g. retry failed again). */
    FAILED,
    /** Action was not executed at all because a stopping rule blocked it. */
    SKIPPED
}
