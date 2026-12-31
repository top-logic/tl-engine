import {
  React, useFieldLabelProps, rootClassName, OptionValues, optionTooltipProps, useScrollStrip, useRadioSegments,
  ORIENTATION_HORIZONTAL, OptionGroupBlock, optionBlocks, optionGroupsClass,
} from 'tl-react-bridge';
import type { IndexedOption, RadioSegments, TLCellProps } from 'tl-react-bridge';
import ToggleButton from '@mui/material/ToggleButton';
import ToggleButtonGroup from '@mui/material/ToggleButtonGroup';
import { OptionContent, useChoice } from './choice';
import type { OptionDescriptor } from './choice';
import { showsValueOnly } from './field';

const { useMemo } = React;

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
  return group.querySelector('[aria-checked="true"], [aria-pressed="true"]');
}

/** The distance of a bar from the heading of its group above it. */
const BELOW_HEADING = { marginTop: 'var(--tl-space-2xs)' } as const;

/** What {@link SegmentBar} renders; further attributes go to the element of the bar. */
interface SegmentBarProps extends React.AriaAttributes {
  /** The ID of the bar. */
  id?: string;

  /** The role of the bar. */
  role: string;

  /** The class of the bar. */
  className?: string;

  /** Handles the keys pressed in the bar, before the group moves its focus with the arrow keys. */
  onKeyDownCapture?: React.KeyboardEventHandler;

  /** The options of the bar, each with its position among all options of the field. */
  entries: IndexedOption[];

  /** The values of the chosen options. */
  chosen: string[];

  /** Whether the field takes several values. */
  multiSelect: boolean;

  /** Whether the field is disabled. */
  disabled: boolean;

  /** Whether the value of the field is invalid. */
  hasError: boolean;

  /** Whether the bar stands below the heading of its group. */
  headed?: boolean;

  /** The keyboard operation of the segments of all bars of the field. */
  segments: RadioSegments;

  /** Called when the segment of the given option is pressed. */
  onPress: (option: OptionDescriptor) => void;
}

/**
 * The segments of a field, or of one group of its options, as a `ToggleButtonGroup`: a scroll strip
 * of its own, which keeps its chosen segment and each segment getting the focus or a tap in view.
 */
function SegmentBar({
  entries, chosen, multiSelect, disabled, hasError, headed = false, segments, onPress, ...root
}: SegmentBarProps) {
  // A field choosing several reveals its first chosen segment only when the bar appears: a reveal
  // on each change would scroll away from the segment just pressed.
  const strip = useScrollStrip({
    revealKey: multiSelect ? undefined : entries.find(({ option }) => chosen.includes(option.value))?.option.value,
    target: pressedSegment, wheel: false,
  });
  return (
    <ToggleButtonGroup
      ref={strip.listRef}
      {...root}
      exclusive={!multiSelect}
      value={multiSelect ? chosen : chosen[0] ?? null}
      disabled={disabled}
      color={hasError ? 'error' : 'primary'}
      size="small"
      sx={headed ? { ...SCROLL_ON_TOUCH, ...BELOW_HEADING } : SCROLL_ON_TOUCH}
      onFocus={(e) => strip.reveal(e.target, true)}
    >
      {entries.map(({ option, index }) => (
        <ToggleButton key={option.value} value={option.value}
          ref={(element: HTMLElement | null) => segments.setSegment(index, element)}
          tabIndex={segments.tabIndexOf(index)}
          {...(multiSelect ? {}
            : { role: 'radio', 'aria-checked': chosen.includes(option.value), 'aria-pressed': undefined })}
          onClick={(e) => {
            // iOS Safari gives a tapped button no focus, so the focus reveal does not apply there.
            strip.reveal(e.currentTarget, true);
            onPress(option);
          }}
          {...optionTooltipProps(option)}>
          <OptionContent option={option} />
        </ToggleButton>
      ))}
    </ToggleButtonGroup>
  );
}

/**
 * Renders the state of a TopLogic choice field whose options are the segments of one bar (module
 * name `TLSegmentedChoice`, `DropdownSelectState`) as an MUI `ToggleButtonGroup`.
 *
 * <p>A field choosing one option is a `radiogroup` whose segments are the radios, operated as
 * TLSegmentedChoice is (see useRadioSegments): one tab stop, the arrow keys moving the choice from
 * segment to segment; pressing a segment chooses its option, pressing the chosen one clears the field
 * unless it is mandatory. A field choosing several is a `group` whose segments are toggles with
 * `aria-pressed`, each a tab stop of its own that Space and Enter press. Each change sends
 * `valueChanged` with the values of the chosen options (see {@link useChoice}).</p>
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
 * <p>Grouped options (`groups`, see optionBlocks) stand in one bar per group, each a scroll strip of its
 * own below the heading of the group, in a group named by the heading ({@link OptionGroupBlock}), as in
 * TLSegmentedChoice. The bars stand one below the other or, with orientation `horizontal`, side by
 * side; the options belonging to no group follow last, without heading. The element around the bars
 * then carries the control ID, the role and the label. The arrow keys move through the segments of all
 * bars. The chosen values are shown group by group as well.</p>
 *
 * <p>Not used: label, errorMessage, hasWarnings, tooltip, placeholder, nullable, submitOnEnter,
 * optionsLoaded (the server sends the complete option list with the control), customOrder, noFilter,
 * emptyOptionLabel.</p>
 */
const MuiSegmentedChoiceAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const { state, value, options, press, choose, goto } = useChoice();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const multiSelect = state.multiSelect === true;
  const disabled = state.disabled === true;
  const chosen = value.map(option => option.value);
  const blocks = useMemo(() => optionBlocks(options, state.groups), [options, state.groups]);
  const segments = useRadioSegments({
    count: options.length, selected: options.findIndex(option => chosen.includes(option.value)), radio: !multiSelect,
    disabled, onSelect: index => choose([options[index]]),
  });

  if (state.hidden === true) {
    return null;
  }
  if (showsValueOnly(state)) {
    return <OptionValues id={controlId} className={rootClassName(state)} value={value} groups={state.groups}
      onGoto={goto} />;
  }

  const hasError = state.hasError === true;
  const field = {
    id: controlId, ...labelProps, 'aria-invalid': hasError || undefined, role: multiSelect ? 'group' : 'radiogroup',
    // Before the group sees the key: its arrow keys move the focus within one bar, not the choice.
    onKeyDownCapture: segments.onKeyDown,
  };
  const bar = { chosen, multiSelect, disabled, hasError, segments, onPress: press };
  if (blocks === null) {
    return <SegmentBar {...field} {...bar} className={rootClassName(state)}
      entries={options.map((option, index) => ({ option, index }))} />;
  }
  return (
    <div {...field} className={rootClassName(state, optionGroupsClass(state.orientation === ORIENTATION_HORIZONTAL))}>
      {blocks.map(block => (
        <OptionGroupBlock key={block.key} id={`${controlId}-group-${block.key}`} label={block.label}>
          <SegmentBar {...bar} role="presentation" headed={block.label !== undefined} entries={block.entries} />
        </OptionGroupBlock>
      ))}
    </div>
  );
};

export default MuiSegmentedChoiceAdapter;
