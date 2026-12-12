package com.paysave.service;

import com.paysave.model.RootCause;

/**
 * The classifier's verdict: a bucket, a confidence in [0,1], and a plain-English
 * reasoning string that gets written straight into failure_events / audit_log so a
 * human (or a judge) can see exactly why the agent decided what it decided.
 */
public record ClassificationResult(RootCause rootCause, double confidence, String reasoning) {
}
