/**
 * The chosen options of a field with a `DropdownSelectState`, and the ways to change them, shared by
 * all controls offering such a choice.
 */

import { useCallback } from 'react';
import { CMD_VALUE_CHANGED } from './command-channel';
import type { OptionDescriptor } from './option-values';
import { moveItem, usePendingValue } from './pending-value';
import { useTLState } from './tl-react-bridge';

/** Argument of {@link CMD_VALUE_CHANGED}: the values of the chosen options. */
const ARG_VALUE = 'value';

/**
 * Command entering a text of the user's own as the value of a select field that accepts free entry
 * (freeEntry). Must match `EnterTextArguments#COMMAND`.
 */
export const CMD_ENTER_TEXT = 'enterText';

/** Argument of {@link CMD_ENTER_TEXT}: the text entered. Must match `EnterTextArguments#TEXT`. */
export const ARG_TEXT = 'text';

/** The value of a field without a chosen option, shared so that it keeps its identity. */
const NO_OPTIONS: OptionDescriptor[] = [];

function chosenOptions(state: Record<string, unknown>): OptionDescriptor[] {
  return (state.value as OptionDescriptor[] | null | undefined) ?? NO_OPTIONS;
}

function idOf(option: OptionDescriptor): string {
  return option.value;
}

function toArgs(selection: OptionDescriptor[]): Record<string, unknown> {
  return { [ARG_VALUE]: selection.map(idOf) };
}

function contains(selection: OptionDescriptor[], option: OptionDescriptor): boolean {
  return selection.some((other) => other.value === option.value);
}

/** The chosen options of a field and the ways to change them, see {@link useChoiceValue}. */
export interface ChoiceValue {
  /** The chosen options: those the user's edits lead to, until the server has answered them. */
  value: OptionDescriptor[];

  /** The {@link ChoiceValue.value} right now, for a handler running before the next render. */
  current(): OptionDescriptor[];

  /**
   * Chooses the given options. In a field taking several, this adds and removes the options in which
   * they differ from the {@link ChoiceValue.current} ones, the added ones at the end.
   */
  choose(selection: OptionDescriptor[]): void;

  /**
   * Presses the given option: toggles it in or out of a field taking several options; chooses it in a
   * field taking one, where pressing the chosen option clears the field unless it is mandatory.
   */
  press(option: OptionDescriptor): void;

  /**
   * Adds the given options to the chosen ones of a field taking several, in their order and with one
   * change of the value; those already chosen are left out, and without any other nothing is sent.
   */
  add(options: readonly OptionDescriptor[]): void;

  /** Moves the chosen option at the position `from` to the position `to`. */
  move(from: number, to: number): void;

  /**
   * The text the field has refused as free entry, to be shown with the error of the field until the
   * user corrects it; `null` without one. An option chosen meanwhile replaces it at once.
   */
  rejectedText: string | null;

  /**
   * Takes a text of the user's own as the value, or as one more value. A blank one withdraws the
   * {@link ChoiceValue.rejectedText} and is not sent without one.
   */
  enterText(text: string): void;
}

/**
 * The chosen options of the enclosing field.
 *
 * <p>An edit is shown at once and is what the next one starts from, however often the field renders
 * before the server answers (see {@link usePendingValue}). A disabled or read-only field sends
 * nothing.</p>
 */
export function useChoiceValue(): ChoiceValue {
  const state = useTLState();
  const { value, edited, current, edit, editOnServer } = usePendingValue(chosenOptions);

  const locked = state.disabled === true || state.editable === false;
  const multiSelect = state.multiSelect === true;
  const mandatory = state.mandatory === true;
  const rejectedText = edited ? null : (state.rejectedText as string | null | undefined) ?? null;

  const choose = useCallback((selection: OptionDescriptor[]) => {
    if (locked) return;
    if (!multiSelect) {
      edit(CMD_VALUE_CHANGED, () => selection, toArgs);
      return;
    }
    const before = current();
    const added = selection.filter((option) => !contains(before, option));
    const removed = before.filter((option) => !contains(selection, option));
    edit(CMD_VALUE_CHANGED, (chosen) => [
      ...chosen.filter((option) => !contains(removed, option)),
      ...added.filter((option) => !contains(chosen, option)),
    ], toArgs);
  }, [locked, multiSelect, current, edit]);

  const press = useCallback((option: OptionDescriptor) => {
    const before = current();
    if (!contains(before, option)) {
      choose(multiSelect ? [...before, option] : [option]);
    } else if (multiSelect) {
      choose(before.filter((other) => other.value !== option.value));
    } else if (!mandatory) {
      // The only way to empty a single-valued field without a clear button.
      choose(NO_OPTIONS);
    }
  }, [multiSelect, mandatory, current, choose]);

  const add = useCallback((options: readonly OptionDescriptor[]) => {
    const before = current();
    const added = options.filter((option) => !contains(before, option));
    if (added.length > 0) choose([...before, ...added]);
  }, [current, choose]);

  const move = useCallback((from: number, to: number) => {
    if (locked) return;
    edit(CMD_VALUE_CHANGED, moveItem(current(), from, to, idOf), toArgs);
  }, [locked, current, edit]);

  const enterText = useCallback((text: string) => {
    const entered = text.trim();
    if (locked || (entered === '' && rejectedText === null)) return;
    editOnServer(CMD_ENTER_TEXT, { [ARG_TEXT]: entered });
  }, [locked, rejectedText, editOnServer]);

  return { value, current, choose, press, add, move, rejectedText, enterText };
}
