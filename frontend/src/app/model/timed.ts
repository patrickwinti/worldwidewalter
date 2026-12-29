/** A payload with a deadline, as epoch milliseconds on the clock of this device. */
export type Timed<T> = T & { deadline?: number };

/**
 * Turns the time left, as sent by the backend, into a deadline on this device's own clock, so a
 * phone whose clock is wrong still counts down correctly. Call it when the response arrives: the
 * time left is only true at that moment.
 *
 * @param dto the payload the backend sent
 * @param remainingMs milliseconds left when it was sent; none if the phase has no deadline
 */
export function withDeadline<T extends object>(dto: T, remainingMs: number | null | undefined): Timed<T> {
  return { ...dto, deadline: remainingMs == null ? undefined : Date.now() + remainingMs };
}
