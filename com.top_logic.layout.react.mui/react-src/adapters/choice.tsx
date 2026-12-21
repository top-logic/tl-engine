import { React, useTLState, useTLCommand, useChoiceValue, usePart, ThemeIcon } from 'tl-react-bridge';
import type { ChoiceValue, ColorRole, DropdownSelectStateJson, OptionDescriptor } from 'tl-react-bridge';
import Stack from '@mui/material/Stack';

export type { OptionDescriptor } from 'tl-react-bridge';

const { useCallback } = React;

/** Command sent when the user follows the link of a displayed value. */
export const CMD_GOTO = 'goto';

/** Argument of {@link CMD_GOTO}: the value of the option to display. */
export const ARG_OPTION = 'option';

/** Size class of the design system for the icon of an option. */
const ICON_CLASS = 'tl-icon-sm';

/**
 * An option as its icon followed by its label; a value with a color role is the part `Chip` of that
 * role, as TopLogic draws it.
 */
export function OptionContent({ option }: { option: OptionDescriptor }) {
  const Chip = usePart('Chip');
  if (option.colorRole) {
    return <Chip colorRole={option.colorRole as ColorRole} icon={option.image} label={option.label} />;
  }
  return (
    <Stack component="span" direction="row" spacing={0.5} sx={{ alignItems: 'center' }}>
      {option.image && <ThemeIcon encoded={option.image} className={ICON_CLASS} />}
      <span>{option.label}</span>
    </Stack>
  );
}

/** The state of a choice field, its chosen options and how to change them, see {@link useChoice}. */
export interface Choice extends ChoiceValue {
  /** The state of the field. */
  state: Partial<DropdownSelectStateJson>;

  /** The options that can be chosen. */
  options: OptionDescriptor[];

  /** Leads to the place the given option is displayed at. */
  goto: (optionValue: string) => void;
}

/**
 * The choice of a field with a `DropdownSelectState`, shared by the choice adapters: its state, and
 * its value with the edits of the bridge (see {@link useChoiceValue}).
 */
export function useChoice(): Choice {
  const state = useTLState<Partial<DropdownSelectStateJson>>();
  const sendCommand = useTLCommand();
  const choice = useChoiceValue();

  const goto = useCallback((optionValue: string) => {
    sendCommand(CMD_GOTO, { [ARG_OPTION]: optionValue });
  }, [sendCommand]);

  return {
    ...choice,
    state,
    options: (state.options ?? []) as OptionDescriptor[],
    goto,
  };
}
