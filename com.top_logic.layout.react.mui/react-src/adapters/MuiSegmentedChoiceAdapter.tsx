import { React, useFieldLabelProps, rootClassName, OptionValues, optionTooltipProps, useScrollStrip } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import ToggleButton from '@mui/material/ToggleButton';
import ToggleButtonGroup from '@mui/material/ToggleButtonGroup';
import { OptionContent, useChoice } from './choice';
import { showsValueOnly } from './field';

/**
 * The devices with neither hover nor a fine pointer: phones and tablets. The rule of the design
 * system for them (base.css, choice.css), written for the styles of MUI.
 */
const TOUCH_ONLY = '@media (hover: none) and (pointer: coarse)';

/**
 * On a touch-only device the segments keep their full labels on one line and the bar scrolls
 * sideways in its frame without a visible scrollbar, as `tl-segmented` does there (choice.css).
 * Otherwise the group keeps the layout of MUI.
 */
const SCROLL_ON_TOUCH = {
  [TOUCH_ONLY]: {
    maxWidth: '100%',
    overflowX: 'auto',
    overflowY: 'hidden',
    scrollbarWidth: 'none',
    overscrollBehaviorX: 'contain',
    '& .MuiToggleButton-root': { flexShrink: 0, whiteSpace: 'nowrap' },
  },
} as const;

/** The pressed segment to keep in view; in a field choosing several, the first one. */
function pressedSegment(group: HTMLElement): Element | null {
  return group.querySelector('[aria-pressed="true"]');
}

/**
 * Renders the state of a TopLogic choice field whose options are the segments of one bar (module
 * name `TLSegmentedChoice`, `DropdownSelectState`) as an MUI `ToggleButtonGroup`.
 *
 * <p>A field choosing one option is an `exclusive` group: pressing a segment chooses its option,
 * pressing the chosen one clears the field unless it is mandatory, as TLSegmentedChoice does. A
 * field choosing several toggles each segment. Each change sends `valueChanged` with the values of
 * the chosen options (see {@link useChoice}). Each segment is a button with `aria-pressed` and a tab
 * stop of its own that Space and Enter press.</p>
 *
 * <p>Mapping from the control state besides: an option → its icon and label, the part `Chip`
 * where it has a color role ({@link OptionContent}); hasError → `aria-invalid` and the color
 * `error`; a field that is not editable shows the chosen values ({@link OptionValues});
 * disabled → the group disabled; hidden → nothing is rendered. The group carries the control ID
 * and is labelled by the surrounding form field. Every segment offers the explanation of its
 * option as tooltip (see optionTooltipProps).</p>
 *
 * <p>On a touch-only device no tooltip shows before a tap, and a tap presses the segment. There the
 * segments keep their full labels on one line, and the group scrolls sideways in its frame. It is
 * a scroll strip as the tab strip is (useScrollStrip): it keeps the chosen segment of a field
 * choosing one in view, the first chosen one when it appears, and each segment that gets the
 * focus or a tap (iOS Safari gives a tapped button no focus). Where the group does not scroll,
 * this changes nothing. The group sits in the content of a form and leaves the mouse wheel to it.</p>
 *
 * <p>Not reproduced: the radio keyboard pattern of a field choosing one (TLSegmentedChoice is one
 * tab stop whose arrow keys move the choice); the MUI group has no such mode. Not used: label,
 * errorMessage, hasWarnings, tooltip, placeholder, nullable, submitOnEnter, optionsLoaded (the
 * server sends the complete option list with the control), customOrder, noFilter,
 * emptyOptionLabel, orientation.</p>
 */
const MuiSegmentedChoiceAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const { state, value, options, press, goto } = useChoice();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const multiSelect = state.multiSelect === true;
  // A field choosing several reveals its first chosen segment only when the group appears: a reveal
  // on each change would scroll away from the segment just pressed.
  const strip = useScrollStrip({
    revealKey: multiSelect ? undefined : value[0]?.value, target: pressedSegment, wheel: false,
  });

  if (state.hidden === true) {
    return null;
  }
  if (showsValueOnly(state)) {
    return <OptionValues id={controlId} className={rootClassName(state)} value={value} onGoto={goto} />;
  }

  const hasError = state.hasError === true;
  const chosen = value.map(option => option.value);
  return (
    <ToggleButtonGroup
      ref={strip.listRef}
      id={controlId}
      {...labelProps}
      aria-invalid={hasError || undefined}
      exclusive={!multiSelect}
      value={multiSelect ? chosen : chosen[0] ?? null}
      disabled={state.disabled === true}
      color={hasError ? 'error' : 'primary'}
      size="small"
      className={rootClassName(state)}
      sx={SCROLL_ON_TOUCH}
      onFocus={(e) => strip.reveal(e.target, true)}
    >
      {options.map(option => (
        <ToggleButton key={option.value} value={option.value}
          onClick={(e) => {
            // iOS Safari gives a tapped button no focus, so the focus reveal does not apply there.
            strip.reveal(e.currentTarget, true);
            press(option);
          }}
          {...optionTooltipProps(option)}>
          <OptionContent option={option} />
        </ToggleButton>
      ))}
    </ToggleButtonGroup>
  );
};

export default MuiSegmentedChoiceAdapter;
