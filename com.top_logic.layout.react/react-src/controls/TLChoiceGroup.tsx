import { React, useTLState, useTLCommand, useChoiceValue, rootClassName, useFieldLabelProps, usePart, OptionValues, optionTooltipProps } from 'tl-react-bridge';
import type { TLCellProps, DropdownSelectStateJson } from 'tl-react-bridge';
import { ARG_OPTION, CMD_GOTO, OptionLabel } from './selectOptions';
import type { OptionDescriptor } from './selectOptions';
import { fieldStateAttrs, showsValueOnly, validationOf } from './form/fieldState';
import { ORIENTATION_HORIZONTAL, OptionGroupBlock, optionBlocks, optionGroupsClass } from './optionGroups';

const { useCallback, useMemo } = React;

/**
 * A select field offering every option as a radio button, or as a checkbox where it takes several
 * values.
 *
 * Every option is read at a glance together with its label, which suits a handful of mutually
 * exclusive options in a form. A field taking one value that is not mandatory offers the choice of
 * no value as a radio of its own, the first one, labelled with the empty option label.
 *
 * The inputs are native: the radios of a field share one name, so the browser makes the group one
 * stop in the tab order whose arrow keys move the selection; each checkbox is a tab stop of its own
 * and toggles with the space key. An option's text names its input through the `label` wrapping
 * both, which also makes the text part of the input's hit area; the field's label names the group as
 * a whole (see FieldLabelContext).
 *
 * Design system: radios are `tl-radio` in a `tl-choice` label, checkboxes are drawn by the part
 * `Checkbox` with the option as their label; all within a `tl-choice-group` (role `radiogroup` for
 * one value, `group` for several). The options stand one
 * below the other (`tl-choice-group--vertical`) unless the server asks for them side by side, where
 * they wrap onto further lines. The field's state is an attribute (see fieldStateAttrs): on the radio
 * group, or on every checkbox, since a `group` takes no `aria-invalid`. A read-only field shows its
 * values in `tl-select__values`, as the dropdown does; a disabled field renders every input inactive
 * (native `disabled`, see showsValueOnly).
 *
 * Every option - its radio button with its text, its checkbox and the label beside it - offers the
 * explanation of the option as tooltip (see optionTooltipProps), which the server answers.
 *
 * Grouped options (see optionBlocks) stand in one block per group, `tl-option-groups__group`, its
 * heading above its options, which stand one below the other in a `tl-choice-group--vertical`. The
 * blocks stand one below the other in a `tl-option-groups`, or side by side, wrapping onto further
 * lines, where the server asks for the options side by side. The group of the options belonging to
 * no group comes last, without heading. The choice of no value precedes the blocks as a block of its
 * own. Since the radios share one name across the blocks, the arrow keys move through all of them.
 *
 * The server hands this control the complete option list as soon as it is displayed - there is no
 * moment at which it could ask for it.
 */
const TLChoiceGroup: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<DropdownSelectStateJson>>();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const sendCommand = useTLCommand();
  const Checkbox = usePart('Checkbox');

  const { value, choose, press } = useChoiceValue();
  const options = (state.options ?? []) as OptionDescriptor[];
  const multiSelect = state.multiSelect === true;
  const mandatory = state.mandatory === true;
  const disabled = state.disabled === true;
  const horizontal = state.orientation === ORIENTATION_HORIZONTAL;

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

  const verticalClass = 'tl-choice-group tl-choice-group--vertical';
  const groupClass = blocks
    ? optionGroupsClass(horizontal)
    : horizontal ? 'tl-choice-group' : verticalClass;

  /** Lays out the rendered options: as they are, or in the blocks of their groups. */
  const layout = (render: (option: OptionDescriptor) => React.ReactNode) =>
    blocks
      ? blocks.map((block) => (
        <OptionGroupBlock key={block.key} id={`${controlId}-group-${block.key}`} label={block.label} className={verticalClass}>
          {block.entries.map(({ option }) => render(option))}
        </OptionGroupBlock>
      ))
      : options.map(render);

  if (multiSelect) {
    // A group takes no aria-invalid: each checkbox carries the field's check state itself.
    const validation = validationOf(state);
    return (
      <div id={controlId} {...labelProps} role="group" className={rootClassName(state, groupClass)}>
        {layout((option) => (
          <Checkbox
            key={option.value}
            label={<span {...optionTooltipProps(option)}><OptionLabel option={option} /></span>}
            {...optionTooltipProps(option)}
            checked={selectedIds.has(option.value)}
            disabled={disabled}
            validation={validation}
            onChange={() => press(option)}
          />
        ))}
      </div>
    );
  }

  const noValue = !mandatory && (
    <label className="tl-choice tl-type-body">
      <input
        type="radio"
        className="tl-radio"
        name={controlId}
        checked={value.length === 0}
        disabled={disabled}
        onChange={() => choose([])}
      />
      <span>{state.emptyOptionLabel ?? ''}</span>
    </label>
  );

  return (
    <div
      id={controlId}
      {...labelProps}
      role="radiogroup"
      className={rootClassName(state, groupClass)}
      {...fieldStateAttrs(state)}
    >
      {noValue && blocks
        ? <div className="tl-option-groups__group"><div className={verticalClass}>{noValue}</div></div>
        : noValue}
      {layout((option) => (
        <label key={option.value} className="tl-choice tl-type-body" {...optionTooltipProps(option)}>
          <input
            type="radio"
            className="tl-radio"
            name={controlId}
            checked={selectedIds.has(option.value)}
            disabled={disabled}
            onChange={() => choose([option])}
          />
          <OptionLabel option={option} />
        </label>
      ))}
    </div>
  );
};

export default TLChoiceGroup;
