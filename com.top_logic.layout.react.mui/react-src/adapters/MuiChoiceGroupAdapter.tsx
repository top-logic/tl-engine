import {
  React, useFieldLabelProps, rootClassName, usePart, OptionValues, optionTooltipProps, ORIENTATION_HORIZONTAL,
  OptionGroupBlock, optionBlocks, optionGroupsClass,
} from 'tl-react-bridge';
import type { TLCellProps, FieldValidation } from 'tl-react-bridge';
import FormControlLabel from '@mui/material/FormControlLabel';
import FormGroup from '@mui/material/FormGroup';
import Radio from '@mui/material/Radio';
import RadioGroup from '@mui/material/RadioGroup';
import { OptionContent, useChoice } from './choice';
import type { OptionDescriptor } from './choice';
import { showsValueOnly } from './field';

/** The value of the radio button choosing no option. */
const EMPTY = '';

/**
 * Renders the state of a TopLogic choice field offering a radio button or a checkbox for every
 * option (module name `TLChoiceGroup`, `DropdownSelectState` with display `radio`) with MUI
 * `RadioGroup` and `Radio`s, each option in a `FormControlLabel`, or - for a field choosing several
 * options - a `FormGroup` of checkboxes drawn by the part `Checkbox` with the option as their label,
 * so that they look like the checkboxes everywhere else.
 *
 * <p>A field choosing one option that is not mandatory offers the choice of no option as a radio
 * of its own, the first one, labelled with emptyOptionLabel, as TLChoiceGroup does. The inputs are
 * native: the radios share one name, so the group is one tab stop whose arrow keys move the
 * choice; each checkbox is a tab stop of its own that Space toggles. Each change sends
 * `valueChanged` with the values of the chosen options (see {@link useChoice}).</p>
 *
 * <p>Mapping from the control state besides: orientation `horizontal` → `row`; an option → its
 * icon and label ({@link OptionContent}); hasError → `aria-invalid` and the color `error` on the radio
 * group, or the validation `error` of every checkbox (a group of several takes none); hasWarnings →
 * the validation `warning` of every checkbox; a field that is not editable
 * shows the chosen values ({@link OptionValues}); disabled → every input disabled; hidden →
 * nothing is rendered. The group (role `radiogroup` or `group`) carries the control ID and is
 * labelled by the surrounding form field. Every option - its radio button with its label, its
 * checkbox and the label beside it - offers the explanation of the option as tooltip (see
 * optionTooltipProps).</p>
 *
 * <p>Grouped options (`groups`, see optionBlocks) stand in one block per group with the heading of the
 * group above its options, a group named by its heading ({@link OptionGroupBlock}), as in
 * TLChoiceGroup: the options of a block one below the other, the blocks one below the other or, with
 * orientation `horizontal`, side by side. The choice of no option is a block of its own before them,
 * the options belonging to no group follow last, without heading. The radios of all blocks share
 * one name, so the arrow keys move through all of them. The chosen values are shown group by group
 * as well.</p>
 *
 * <p>Not used: label, errorMessage, hasWarnings of a radio group, tooltip, placeholder, nullable, submitOnEnter,
 * optionsLoaded (the server sends the complete option list with the control), customOrder,
 * noFilter.</p>
 */
const MuiChoiceGroupAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const { state, value, options, press, choose, goto } = useChoice();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const Checkbox = usePart('Checkbox');

  if (state.hidden === true) {
    return null;
  }
  if (showsValueOnly(state)) {
    return <OptionValues id={controlId} className={rootClassName(state)} value={value} groups={state.groups}
      onGoto={goto} />;
  }

  const disabled = state.disabled === true;
  const hasError = state.hasError === true;
  const row = state.orientation === ORIENTATION_HORIZONTAL;
  const color = hasError ? 'error' : 'primary';
  const chosen = new Set(value.map(option => option.value));

  const blocks = optionBlocks(options, state.groups);
  /** Lays out the rendered options: as they are, or in the blocks of their groups after the given first entry. */
  const layout = (render: (option: OptionDescriptor) => React.ReactNode, first?: React.ReactNode) =>
    blocks === null ? <>{first}{options.map(render)}</> : (
      <div className={optionGroupsClass(row)}>
        {first && <OptionGroupBlock id={`${controlId}-group-empty`}>{first}</OptionGroupBlock>}
        {blocks.map(block => (
          <OptionGroupBlock key={block.key} id={`${controlId}-group-${block.key}`} label={block.label}>
            <FormGroup>{block.entries.map(({ option }) => render(option))}</FormGroup>
          </OptionGroupBlock>
        ))}
      </div>
    );

  if (state.multiSelect === true) {
    const validation: FieldValidation | undefined =
      hasError ? 'error' : state.hasWarnings === true ? 'warning' : undefined;
    return (
      <FormGroup id={controlId} role="group" {...labelProps} row={row} className={rootClassName(state)}>
        {layout(option => (
          <Checkbox
            key={option.value}
            label={<span {...optionTooltipProps(option)}><OptionContent option={option} /></span>}
            {...optionTooltipProps(option)}
            checked={chosen.has(option.value)}
            disabled={disabled}
            validation={validation}
            onChange={() => press(option)}
          />
        ))}
      </FormGroup>
    );
  }

  const handleChange = (_event: React.ChangeEvent<HTMLInputElement>, optionValue: string) => {
    const option = options.find(candidate => candidate.value === optionValue);
    choose(option ? [option] : []);
  };

  return (
    <RadioGroup
      id={controlId}
      {...labelProps}
      aria-invalid={hasError || undefined}
      name={controlId}
      row={row}
      value={value[0]?.value ?? EMPTY}
      onChange={handleChange}
      className={rootClassName(state)}
    >
      {layout(option => (
        <FormControlLabel
          key={option.value}
          value={option.value}
          label={<OptionContent option={option} />}
          disabled={disabled}
          control={<Radio color={color} />}
          {...optionTooltipProps(option)}
        />
      ), state.mandatory !== true && (
        <FormControlLabel value={EMPTY} label={state.emptyOptionLabel ?? ''} disabled={disabled}
          control={<Radio color={color} />} />
      ))}
    </RadioGroup>
  );
};

export default MuiChoiceGroupAdapter;
