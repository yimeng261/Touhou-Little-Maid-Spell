package com.github.yimeng261.maidspell.api;

/**
 * Opt-in movement authority for entities that must ignore external movement writes.
 *
 * <p>Unlike {@code IAuthoritativeHealth}, this contract is about <b>who is driving</b>:
 * a write is accepted only while the entity's own {@code aiStep} call stack is active,
 * or during an explicit internal bypass. The {@code Entity#setPosRaw} mixin and the
 * entity's own overrides consult {@link #maidspell$canChangeMovement()} before applying
 * any position or velocity change.</p>
 *
 * <p>The client never blocks: spawn, teleport and interpolation packets must keep working,
 * and the server copy is the authority on where the entity actually is.</p>
 */
public interface IMovementGuardedEntity {
    /**
     * @return whether the current movement write is allowed
     */
    boolean maidspell$canChangeMovement();

    /**
     * Records a rejected write for diagnostics.
     *
     * @param method public entry point that was rejected
     */
    void maidspell$onRejectedMovement(String method);

    /**
     * Runs an internal movement write (lifecycle transition, administrator command) that
     * is allowed to bypass the guard.
     */
    void maidspell$withMovementBypass(Runnable action);

    /**
     * @return whether an external movement write would currently be rejected
     */
    boolean maidspell$blocksExternalMovement();
}
