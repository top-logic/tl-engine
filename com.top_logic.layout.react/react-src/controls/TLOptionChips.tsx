import {
  React, useTLState, useTLCommand, useChoiceValue, rootClassName, useFieldLabelProps, usePart, OptionValues,
  optionTooltipProps,
} from 'tl-react-bridge';
import type { TLCellProps, DropdownSelectStateJson, ColorRole } from 'tl-react-bridge';
import { ARG_OPTION, CMD_GOTO } from './selectOptions';
import type { OptionDescriptor } from './selectOptions';
import { fieldStateAttrs, showsValueOnly, validationOf } from './form/fieldState';
import { ORIENTATION_HORIZONTAL, OptionGroupBlock, optionBlocks, optionGroupsClass } from './optionGroups';

const { useCallback, useMemo } = React;

/**
 * A select field whose every option is a toggle of its own, laid out as a cloud that wraps onto as
 * many lines as it needs.
 *
 * The whole option list is on screen, so what is on, what is off and what else could be chosen are
 * read without opening anything, and each is changed with one click. A field taking several values
 * toggles each independently; a field taking one switches the selection to the clicked option, and
 * a click on the selected option clears it unless the field is mandatory.
 *
 * Each option is a toggle drawn by the part `Chip`, pressed while the option is chosen, with the
 * image and the color role of the option, in a `tl-chip-group` of the design system, which carries
 * the field's state (see fieldStateAttrs); every chip is given that state as its validation, too. A
 * read-only field shows its values as the other choice fields do (OptionValues); a disabled field
 * renders every chip disabled (see showsValueOnly). Every chip offers the explanation of its option
 * as tooltip (see optionTooltipProps), which the server answers.
 *
 * Grouped options (see optionBlocks) stand in one block per group, `tl-option-groups__group`, its
 * heading above a `tl-chip-group` of its chips. The blocks stand one below the other in a
 * `tl-option-groups`, which then carries the field's state, or side by side, wrapping onto further
 * lines, where the server lays the field out horizontally. The group of the options belonging to no
 * group comes last, without heading.
 *
 * The server hands this control the complete option list as soon as it is displayed - there is no
 * moment at which it could ask for it.
 */
const TLOptionChips: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<DropdownSelectStateJson>>();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const sendCommand = useTLCommand();
  const Chip = usePart('Chip');

  const { value, press } = useChoiceValue();
  const options = (state.options ?? []) as OptionDescriptor[];
  const multiSelect = state.multiSelect === true;
  const mandatory = state.mandatory === true;
  const disabled = state.disabled === true;

  const selectedIds = useMemo(() => new Set(value.map((v) => v.value)), [value]);
  const blocks = useMemo(() => optionBlocks(options, state.groups), [options, state.groups]);

  /** Leads to the place the given option is displayed at. */
  const goto = useCallback(
    (optionValue: string) => {
      sendCommand(CMD_GOTO, { [ARG_OPTION]: optionValue });
    },
    [sendCommand]
  );

  if (showsValueOnly(state)) {
    return (
      <OptionValues id={controlId} className={rootClassName(state)} value={value} groups={state.valueGroups} onGoto={goto} />
    );
  }

  const validation = validationOf(state);
  const renderChip = (option: OptionDescriptor) => (
    <Chip
      key={option.value}
      label={option.label}
      icon={option.image}
      colorRole={(option.colorRole || undefined) as ColorRole | undefined}
      pressed={selectedIds.has(option.value)}
      validation={validation}
      disabled={disabled}
      onClick={() => press(option)}
      {...optionTooltipProps(option)}
    />
  );
  return (
    <div
      id={controlId}
      {...labelProps}
      role="group"
      className={rootClassName(
        state, blocks ? optionGroupsClass(state.orientation === ORIENTATION_HORIZONTAL) : 'tl-chip-group')}
      {...fieldStateAttrs(state, false)}
    >
      {blocks
        ? blocks.map((block) => (
          <OptionGroupBlock key={block.key} id={`${controlId}-group-${block.key}`} label={block.label} className="tl-chip-group">
            {block.entries.map(({ option }) => renderChip(option))}
          </OptionGroupBlock>
        ))
        : options.map(renderChip)}
    </div>
  );
};

export default TLOptionChips;
