import { React, useTLState, useTLCommand, useChoiceValue, rootClassName, useFieldLabelProps, OptionValues, optionTooltipProps, useScrollStrip } from 'tl-react-bridge';
import type { TLCellProps, DropdownSelectStateJson } from 'tl-react-bridge';
import { ARG_OPTION, CMD_GOTO, OptionContent, optionRoleAttr } from './selectOptions';
import type { OptionDescriptor } from './selectOptions';
import type { OptionBlock } from './optionGroups';
import { fieldStateAttrs, showsValueOnly } from './form/fieldState';
import { radioArrowTarget } from './radioGroupKey';
import { ORIENTATION_HORIZONTAL, OptionGroupBlock, optionBlocks, optionGroupsClass } from './optionGroups';

const { useCallback, useMemo, useRef } = React;

/** The selected segment to keep in view; in a field taking several values, the first one. */
function selectedSegment(bar: HTMLElement): Element | null {
  return bar.querySelector('[aria-checked="true"], [aria-pressed="true"]');
}

/** Reveals the given segment in the bar it stands in. */
type RevealSegment = (segment: Element) => void;

/**
 * The bar of the segments of one group of options, with its heading: a scroll strip of its own,
 * which keeps its selected segment and each segment getting the focus or a tap in view, as the bar
 * of the options without groups does.
 */
function GroupBar({
  id,
  block,
  multiSelect,
  selectedIds,
  renderSegment,
}: {
  id: string;
  block: OptionBlock;
  multiSelect: boolean;
  selectedIds: Set<string>;
  renderSegment: (option: OptionDescriptor, index: number, reveal: RevealSegment) => React.ReactNode;
}) {
  const selectedIndex = block.entries.findIndex(({ option }) => selectedIds.has(option.value));
  const strip = useScrollStrip({
    revealKey: multiSelect ? undefined : selectedIndex, target: selectedSegment, wheel: false,
  });
  const reveal = useCallback((segment: Element) => strip.reveal(segment, true), [strip]);
  return (
    <OptionGroupBlock
      id={id}
      label={block.label}
      className="tl-segmented"
      containerRef={strip.listRef}
      onFocus={(e) => strip.reveal(e.target, true)}
    >
      {block.entries.map(({ option, index }) => renderSegment(option, index, reveal))}
    </OptionGroupBlock>
  );
}

/**
 * A select field whose options are the segments of one bar, the selected one filled.
 *
 * The bar reads as one control whose position is the value, which suits a few mutually exclusive
 * options that belong together as one setting. A field taking one value follows the radio-group
 * pattern: the arrow keys move the selection from segment to segment. A field taking several fills
 * every segment that is on.
 *
 * Design system: `tl-segmented` with `tl-segmented__segment` buttons. Selected is an attribute -
 * `aria-checked` in a radio group, `aria-pressed` in a group of several - and so is the field's
 * state (see fieldStateAttrs). The label stands in a `tl-segmented__label`, which ends in an ellipsis
 * where the segment is too narrow. A read-only field shows its values in `tl-select__values`, as the
 * dropdown does; a disabled field renders the bar with every segment an inactive button (native
 * `disabled`, see showsValueOnly). Every segment offers the explanation of its option as tooltip
 * (see optionTooltipProps), which the server answers; it takes the place of the full text of a label
 * cut off by the ellipsis.
 *
 * A touch-only device shows no tooltip before a tap, and a tap chooses the segment. There the
 * segments keep their full labels and the bar scrolls sideways in its frame instead (choice.css).
 * The bar is a scroll strip as the tab strip is (useScrollStrip): it keeps the selected segment in
 * view, and each segment that gets the focus or a tap (iOS Safari gives a tapped button no
 * focus). Where the bar does not scroll, this changes nothing.
 * The bar sits in the content of a form and leaves the mouse wheel to it.
 *
 * Grouped options (see optionBlocks) stand in one bar per group, each in a block
 * `tl-option-groups__group` with the heading of the group above the bar. The blocks stand one below
 * the other in a `tl-option-groups`, which then carries role and state of the field, or side by side,
 * wrapping onto further lines, where the server lays the field out horizontally. The group of the
 * options belonging to no group comes last, without heading. The arrow keys move through the
 * segments of all bars, as through one. Each bar is a scroll strip of its own (GroupBar).
 *
 * The server hands this control the complete option list as soon as it is displayed - there is no
 * moment at which it could ask for it.
 */
const TLSegmentedChoice: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<DropdownSelectStateJson>>();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const sendCommand = useTLCommand();

  const { value, choose, press } = useChoiceValue();
  const options = (state.options ?? []) as OptionDescriptor[];
  const multiSelect = state.multiSelect === true;
  const mandatory = state.mandatory === true;
  const disabled = state.disabled === true;

  const segmentRefs = useRef<(HTMLButtonElement | null)[]>([]);

  const selectedIds = useMemo(() => new Set(value.map((v) => v.value)), [value]);
  const blocks = useMemo(() => optionBlocks(options, state.groups), [options, state.groups]);

  /** The first selected segment, or -1 while nothing is selected. */
  const selectedIndex = useMemo(
    () => options.findIndex((o) => selectedIds.has(o.value)),
    [options, selectedIds]
  );

  // A field taking several values reveals its first selected segment only when the bar appears: a
  // reveal on each change would scroll away from the segment just pressed.
  const strip = useScrollStrip({
    revealKey: multiSelect ? undefined : selectedIndex, target: selectedSegment, wheel: false,
  });

  /** Reveals a segment in the bar of the options without groups. */
  const revealInBar = useCallback((segment: Element) => strip.reveal(segment, true), [strip]);

  /** Leads to the place the given option is displayed at. */
  const goto = useCallback(
    (optionValue: string) => {
      sendCommand(CMD_GOTO, { [ARG_OPTION]: optionValue });
    },
    [sendCommand]
  );

  // The radio pattern: the arrows move the selection, so the bar is operated without the pointer.
  const handleKeyDown = useCallback(
    (e: React.KeyboardEvent) => {
      if (multiSelect || disabled || options.length === 0) return;
      const next = radioArrowTarget(e, selectedIndex, options.length);
      if (next === null) return;
      // Without scrolling: the bar reveals the focused segment by itself, a focus scrolling into view
      // would scroll every ancestor as well.
      segmentRefs.current[next]?.focus({ preventScroll: true });
      choose([options[next]]);
    },
    [multiSelect, disabled, options, selectedIndex, choose]
  );

  if (showsValueOnly(state)) {
    return (
      <OptionValues id={controlId} className={rootClassName(state)} value={value} groups={state.groups} onGoto={goto} />
    );
  }

  // Exactly one segment is reachable by Tab; within the bar the arrows move on, which is what makes
  // a group of radios one stop in the tab order rather than one stop per option.
  const tabStop = selectedIndex < 0 ? 0 : selectedIndex;

  const renderSegment = (option: OptionDescriptor, index: number, reveal: RevealSegment) => {
    const selected = selectedIds.has(option.value);
    return (
      <button
        key={option.value}
        ref={(element) => {
          segmentRefs.current[index] = element;
        }}
        type="button"
        role={multiSelect ? undefined : 'radio'}
        aria-checked={multiSelect ? undefined : selected}
        aria-pressed={multiSelect ? selected : undefined}
        tabIndex={multiSelect || index === tabStop ? 0 : -1}
        className="tl-segmented__segment tl-type-label"
        data-tl-role={optionRoleAttr(option)}
        disabled={disabled}
        onClick={(e) => {
          // iOS Safari gives a tapped button no focus, so the focus reveal does not apply there.
          reveal(e.currentTarget);
          press(option);
        }}
        {...optionTooltipProps(option)}
      >
        <OptionContent option={option} labelClassName="tl-segmented__label" />
      </button>
    );
  };

  return (
    <div
      ref={blocks ? undefined : strip.listRef}
      id={controlId}
      {...labelProps}
      role={multiSelect ? 'group' : 'radiogroup'}
      className={rootClassName(
        state, blocks ? optionGroupsClass(state.orientation === ORIENTATION_HORIZONTAL) : 'tl-segmented')}
      {...fieldStateAttrs(state, !multiSelect)}
      onKeyDown={handleKeyDown}
      onFocus={blocks ? undefined : (e) => strip.reveal(e.target, true)}
    >
      {blocks
        ? blocks.map((block) => (
          <GroupBar
            key={block.key}
            id={`${controlId}-group-${block.key}`}
            block={block}
            multiSelect={multiSelect}
            selectedIds={selectedIds}
            renderSegment={renderSegment}
          />
        ))
        : options.map((option, index) => renderSegment(option, index, revealInBar))}
    </div>
  );
};

export default TLSegmentedChoice;
