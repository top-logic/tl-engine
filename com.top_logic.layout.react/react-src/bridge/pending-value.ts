/**
 * A value the user edits in steps, each sent to the server as the whole value it leads to: the
 * chosen options of a select, the order of the tiles of a dashboard.
 *
 * <p>The server's value arrives some time after the command. Until then the state still holds the
 * value before the edit, and an edit starting from it would undo the one before. {@link
 * usePendingValue} keeps the value the user's edits lead to until the server has answered all of
 * them.</p>
 */

import { useCallback, useContext, useRef, useState } from 'react';
import { answeredEventsDelivered } from './command-channel';
import { TLControlContext, useTLCommand, useTLState } from './tl-react-bridge';

/** A value the user edits, see {@link usePendingValue}. */
export interface PendingValue<T> {
  /** The value to show: what the edits lead to while one of them is unanswered, else the server's. */
  value: T;

  /** Whether the value is the one the user's edits lead to, which the server has not answered yet. */
  edited: boolean;

  /** The {@link PendingValue.value} right now, for a handler running before the next render. */
  current(): T;

  /**
   * Edits the value and sends the result.
   *
   * @param command The command transmitting the value.
   * @param change Builds the value after the edit from the one before. It may run several times, on
   *        different values, so it describes the edit ("add this option") rather than its result.
   * @param toArgs The arguments of the command for the value to transmit.
   */
  edit(command: string, change: (value: T) => T, toArgs: (value: T) => Record<string, unknown>): void;

  /**
   * Sends an edit whose result only the server knows, such as a text it turns into an option. An
   * {@link PendingValue.edit} following it starts from the value the server answers with.
   */
  editOnServer(command: string, args: Record<string, unknown>): void;
}

/**
 * The value of the enclosing control that {@code read} takes from its state, with the edits of the
 * user the server has not answered yet.
 *
 * <p>Each edit starts from the value the one before it transmitted. Once the server has answered all
 * edits and the events of its answers have arrived, its value applies again - also where it refused
 * an edit.</p>
 *
 * @param read Takes the value from the state of the control; must keep its identity.
 */
export function usePendingValue<T>(read: (state: Record<string, unknown>) => T): PendingValue<T> {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const store = useContext(TLControlContext)!.store;

  const [shown, setShown] = useState<{ value: T } | null>(null);
  /** The value shown, ahead of the render showing it. */
  const shownRef = useRef<{ value: T } | null>(null);
  /** The value the last command transmitted, `null` while the server has answered all of them. */
  const sentRef = useRef<{ value: T } | null>(null);
  /** Whether the last edit is one whose result only the server knows. */
  const unknownRef = useRef(false);
  /** The number of edits the server has not answered. */
  const openRef = useRef(0);

  const show = useCallback((next: { value: T } | null) => {
    shownRef.current = next;
    setShown(next);
  }, []);

  const track = useCallback((answer: Promise<unknown>) => {
    openRef.current++;
    void answer.then(answeredEventsDelivered).then(() => {
      openRef.current--;
      if (openRef.current === 0) {
        sentRef.current = null;
        unknownRef.current = false;
        show(null);
      }
    });
  }, [show]);

  const current = useCallback(
    () => (shownRef.current !== null ? shownRef.current.value : read(store.getSnapshot())),
    [read, store]
  );

  const edit = useCallback(
    (command: string, change: (value: T) => T, toArgs: (value: T) => Record<string, unknown>) => {
      const fromServer = unknownRef.current;
      unknownRef.current = false;
      show({ value: change(current()) });
      const transmit = () => {
        const base = fromServer || sentRef.current === null ? read(store.getSnapshot()) : sentRef.current.value;
        const value = change(base);
        sentRef.current = { value };
        return toArgs(value);
      };
      track(sendCommand(command, () => (fromServer ? answeredEventsDelivered().then(transmit) : transmit())));
    },
    [current, read, sendCommand, show, store, track]
  );

  const editOnServer = useCallback(
    (command: string, args: Record<string, unknown>) => {
      unknownRef.current = true;
      track(sendCommand(command, args));
    },
    [sendCommand, track]
  );

  return { value: shown !== null ? shown.value : read(state), edited: shown !== null, current, edit, editOnServer };
}

/** The given list with the item at `from` moved to `to`, for a list of items with a key of their own. */
export function moveItem<T>(
  items: readonly T[], from: number, to: number, keyOf: (item: T) => string,
): (list: T[]) => T[] {
  const key = keyOf(items[from]);
  return (list) => {
    const index = list.findIndex((item) => keyOf(item) === key);
    if (index < 0) {
      return list;
    }
    const result = [...list];
    const [moved] = result.splice(index, 1);
    result.splice(to, 0, moved);
    return result;
  };
}
