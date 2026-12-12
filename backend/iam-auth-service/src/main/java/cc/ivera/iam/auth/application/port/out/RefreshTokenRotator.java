package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.application.command.RefreshRotationCommand;
import cc.ivera.iam.auth.application.model.RefreshRotationResult;

/**
 * Rotates a presented opaque refresh token per RFC 9700: one successor token,
 * at-most-once semantics via CAS, and whole-family revocation on replay.
 * The command is one-shot; implementations destroy the presented buffer.
 */
public interface RefreshTokenRotator {

    RefreshRotationResult rotate(RefreshRotationCommand command);
}
