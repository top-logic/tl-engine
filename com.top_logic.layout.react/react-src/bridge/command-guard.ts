/**
 * The guard against running a command twice that is offered at several places.
 *
 * A command shown by several controls - a button in a toolbar, a second button beside the content, an entry of a
 * context menu - carries the same ID at each of them (`commandId` of the state of a button and of a menu entry). While
 * it is processed, its activation at any of these places is refused, as a second press of the same button is.
 *
 * What runs is known to this page alone: the same command in another browser window, or of another user, is a run of its
 * own.
 */

/** The IDs of the commands being processed. */
const running = new Set<string>();

/** Whether the command with the given ID is being processed; never for a command without an ID. */
export function isCommandRunning(commandId: string | undefined): boolean {
  return commandId !== undefined && running.has(commandId);
}

/**
 * Runs a command, unless it is being processed already.
 *
 * @param commandId The ID of the command, `undefined` for one that is offered at a single place.
 * @param run Starts the command; it is processed until the promise settles.
 * @returns The result of the run, `undefined` for a refused one.
 */
export function runCommandOnce<T>(commandId: string | undefined, run: () => Promise<T>): Promise<T | undefined> {
  if (commandId === undefined) {
    return run();
  }
  if (running.has(commandId)) {
    return Promise.resolve(undefined);
  }
  running.add(commandId);
  return run().finally(() => running.delete(commandId));
}
