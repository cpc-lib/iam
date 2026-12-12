package cc.ivera.iam.audit.interfaces.rest.dto;

import jakarta.validation.constraints.Size;

/** Optional operator note recorded on a replay/discard decision. */
public record DeadLetterDecisionRequest(@Size(max = 512) String note) {
}
