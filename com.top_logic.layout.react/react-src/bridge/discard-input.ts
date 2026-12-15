import { useEffect, useMemo, useRef } from 'react';
import type React from 'react';
import { addBinding, createScope, registerScope } from './keyboard-dispatcher';
import { revertPendingInput, useTLCommand } from './tl-react-bridge';

/** The command discarding the rejected input of a field, see `FormFieldStateJson.discardInput`. */
const CMD_DISCARD_INPUT = 'discardInput';

/** The options of {@link useDiscardInput}. */
export interface DiscardInputOptions {
  /** Whether the field shows a rejected input that can be discarded, its `state.discardInput`. */
  active: boolean;

  /** The control ID of the input of the field. */
  fieldControlId: string | undefined;

  /** The root element of the field. */
  rootRef: React.RefObject<HTMLElement | null>;

  /** The element of the input that takes the focus. */
  focusTarget: () => HTMLElement | null;
}

/**
 * Escape in a field discards the rejected input it shows: the server answers with the value of the
 * field, without an error.
 *
 * <p>What the user has typed since is dropped as well instead of being sent. The focus stays in the
 * field: a button that may vanish with the input - the marker of the error, one emptying the input -
 * hands it to the input.</p>
 *
 * <p>The key is the field's only while the focus is in the field. A list or a popover of the field
 * that is open handles it first and closes. Without a rejected input, Escape is left to what is
 * around the field.</p>
 */
export function useDiscardInput(options: DiscardInputOptions): void {
  const { active, rootRef } = options;
  const sendCommand = useTLCommand();

  const discard = (): void => {
    const focused = document.activeElement;
    if (focused instanceof HTMLButtonElement) {
      const target = options.focusTarget();
      if (target !== null && target !== focused) {
        target.focus();
      }
    }
    if (options.fieldControlId !== undefined) {
      revertPendingInput(options.fieldControlId);
    }
    void sendCommand(CMD_DISCARD_INPUT);
  };
  const discardRef = useRef(discard);
  discardRef.current = discard;

  // Created with the field, not with the rejection: a popover of the field, which has a scope of its
  // own, comes first also where it was open already when the input was rejected.
  const scope = useMemo(() => {
    const result = createScope(() => rootRef.current !== null && rootRef.current.contains(document.activeElement));
    addBinding(result, 'ESCAPE', () => discardRef.current());
    return result;
  }, [rootRef]);
  useEffect(() => (active ? registerScope(scope) : undefined), [active, scope]);
}
