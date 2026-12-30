import { React } from 'tl-react-bridge';
import type { CheckboxPartProps, FieldValidation } from 'tl-react-bridge';
import Checkbox from '@mui/material/Checkbox';
import Switch from '@mui/material/Switch';
import FormControlLabel from '@mui/material/FormControlLabel';
import { createSvgIcon } from '@mui/material/utils';
import { TEXT_PAD_BLOCK, inCompactDensity } from '../density';

/** The padding of a line of label text that makes it as high as the box, per shape of the box. */
const LABEL_PAD_BLOCK: Record<'checkbox' | 'switch', string> = { checkbox: '9px', switch: '7px' };

/**
 * The style of a box with a label: a long label wraps, breaking also a word too long for a line, and
 * the box stands at its first line. A read-only value in the label wraps like a text.
 */
function labelledSx(shape: 'checkbox' | 'switch') {
  return {
    alignItems: 'flex-start',
    // The first line of the label gives the baseline a text beside the whole is aligned at.
    verticalAlign: 'baseline',
    '& .MuiFormControlLabel-label': {
      alignSelf: 'baseline',
      minWidth: 0,
      overflowWrap: 'anywhere',
      paddingBlock: LABEL_PAD_BLOCK[shape],
      ...inCompactDensity({ paddingBlock: TEXT_PAD_BLOCK }),
    },
    '& .MuiFormControlLabel-label .MuiTypography-noWrap': { whiteSpace: 'normal' },
  };
}

/** The MUI color of the box for the state of its value; `primary` for a valid one. */
const COLOR: Record<FieldValidation, 'error' | 'warning'> = {
  error: 'error',
  warning: 'warning',
};

/**
 * The icon of a ticked box drawn outlined: the frame of the box and the tick, without the fill (the
 * Material Design icon `check_box` in its outlined style).
 */
const CheckBoxOutlinedIcon = createSvgIcon(
  <path d="M19 3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.11 0 2-.9 2-2V5c0-1.1-.89-2-2-2m0 16H5V5h14zM17.99 9l-1.41-1.42-6.59 6.59-2.58-2.57-1.42 1.41 4 3.99z" />,
  'CheckBoxOutlined');

/**
 * The icon of an indeterminate box drawn outlined: the frame of the box and the dash, without the
 * fill (the Material Design icon `indeterminate_check_box` in its outlined style).
 */
const IndeterminateCheckBoxOutlinedIcon = createSvgIcon(
  <path d="M17 11H7v2h10zm2-8H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2m0 16H5V5h14z" />,
  'IndeterminateCheckBoxOutlined');

/**
 * Draws the part `Checkbox` ({@link CheckboxPartProps}) with Material UI: the MUI `Checkbox`, or the
 * MUI `Switch` for display `switch`; a box with a label stands in a `FormControlLabel`, at the first
 * line of a label that wraps.
 *
 * <p>Mapping from the props to the MUI props:</p>
 * <ul>
 * <li>checked → `checked`, indeterminate → `indeterminate`, which sets the DOM property of the
 *     input; the input is also marked `aria-checked="mixed"`, which MUI does not set;</li>
 * <li>outlined → the outlined icons of the ticked and of the indeterminate box as `checkedIcon`
 *     and `indeterminateIcon`: frame and mark in the color of the box, without the fill;</li>
 * <li>readOnly → `readOnly` and `aria-readonly`; a press then calls no onChange, and the controlled
 *     input keeps its state; disabled → `disabled`;</li>
 * <li>small → size `small`: a box of 38 pixels with its padding, which fits the selection column of
 *     a table;</li>
 * <li>alignStart → edge `start`: the padding of the touch area hangs over the start edge, so that
 *     the box lines up with the label of its field, as the box beside a label of a
 *     `FormControlLabel` does;</li>
 * <li>validation → color `error` (with `aria-invalid`) or `warning`; required →
 *     `aria-required`;</li>
 * <li>id, ref, name, tabIndex and the passed-through attributes → the input; className → the
 *     `FormControlLabel` of a box with a label, else the root of the box.</li>
 * </ul>
 */
const MuiCheckboxAdapter: React.FC<CheckboxPartProps> = ({
  id, ref, checked, indeterminate, outlined, display, label, small, alignStart, disabled, readOnly, required, validation, name, tabIndex,
  className, onChange, ...attributes
}) => {
  const asSwitch = display === 'switch';
  const mixed = indeterminate === true && !asSwitch;

  const handleChange = (event: React.ChangeEvent<HTMLInputElement>) => {
    if (readOnly || disabled) return;
    onChange?.(event.target.checked);
  };

  const inputProps = {
    ...attributes,
    ref,
    tabIndex,
    'aria-readonly': readOnly || undefined,
    'aria-checked': mixed ? 'mixed' as const : undefined,
    'aria-invalid': validation === 'error' ? true : undefined,
    'aria-required': required || undefined,
  };
  const common = {
    id,
    name,
    checked,
    onChange: handleChange,
    disabled,
    readOnly,
    size: small ? 'small' as const : undefined,
    edge: alignStart && label === undefined ? 'start' as const : undefined,
    color: validation === undefined ? 'primary' as const : COLOR[validation],
    className: label === undefined ? className : undefined,
    slotProps: { input: inputProps },
  };

  const outlinedIcons = outlined === true ? {
    checkedIcon: <CheckBoxOutlinedIcon />,
    indeterminateIcon: <IndeterminateCheckBoxOutlinedIcon />,
  } : {};
  const box = asSwitch
    ? <Switch {...common} />
    : <Checkbox {...common} indeterminate={mixed} {...outlinedIcons} />;
  if (label === undefined) {
    return box;
  }
  return (
    <FormControlLabel className={className} control={box} label={label} disabled={disabled}
      sx={labelledSx(asSwitch ? 'switch' : 'checkbox')} />
  );
};

export default MuiCheckboxAdapter;
