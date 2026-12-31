import React from 'react';
import type { DropdownSelectStateJson } from '../state/control-state';
import type { ColorRole } from './parts';
import { usePart } from './parts';
import { TOOLTIP_ATTR } from './tooltip-host';

/**
 * One option of a choice field as the server describes it, a chosen one or one to choose.
 *
 * <p>The same descriptor carries an option of the list to choose from and a chosen value, so a
 * value looks the same wherever a control shows it. The server always sends its value and
 * label.</p>
 */
export type OptionDescriptor = Partial<DropdownSelectStateJson.Option>
  & Required<Pick<DropdownSelectStateJson.Option, 'value' | 'label'>>;

/**
 * The prefix of the tooltip key of an option, followed by the option's value. The control showing
 * the option answers the key with the option's explanation. Must match
 * `ReactDropdownSelectControl#OPTION_TOOLTIP_PREFIX`.
 */
export const OPTION_TOOLTIP_PREFIX = 'option:';

/**
 * Declares the explanation of the given option as the tooltip of the element the result is spread
 * onto: an entry of the list, a radio button, the chip of a chosen value.
 *
 * <p>The explanation is fetched from the control showing the option once the pointer rests on the
 * element; an option without one shows no tooltip.</p>
 */
export function optionTooltipProps(option: OptionDescriptor): Record<string, string> {
  return { [TOOLTIP_ATTR]: `key:${OPTION_TOOLTIP_PREFIX}${option.value}` };
}

/** Stands between two values shown as plain text, as in the other lists of values on one line. */
const VALUE_SEPARATOR = ', ';

/** The class of the list of the design system. */
const VALUES_CLASS = 'tl-select__values';

/** The class of the list whose values stand in a single line. */
const SINGLE_LINE_CLASS = 'tl-select__values--line';

/** The class of the separator between two values shown as plain text. */
const SEPARATOR_CLASS = 'tl-select__separator';

/** Stands between the heading of a group of values and its values, as in the preview text of the server. */
const HEADING_SEPARATOR = ': ';

/** Stands between two groups of values, as in the preview text of the server. */
const GROUP_SEPARATOR = '; ';

/** The class of the heading of a group of values. */
const GROUP_HEADING_CLASS = 'tl-select__values-heading';

/**
 * The class of the separator between two groups of values, see {@link ValuesBreak}: in a list with room for it, it is a
 * line break whose text is hidden.
 */
export const GROUP_SEPARATOR_CLASS = 'tl-select__values-break';

/** The groups of a choice field as the state sends them, absent or empty where the options are not grouped. */
export type OptionGroups = readonly Partial<DropdownSelectStateJson.OptionGroup>[] | null | undefined;

/**
 * The chosen values of one group, see {@link valueBlocks}.
 */
export interface ValueBlock<T extends OptionDescriptor = OptionDescriptor> {
  /** The index of the group in the groups of the state. */
  group: number;

  /** The heading of the group; absent for the group of the values belonging to no group. */
  label?: string;

  /** The values of the group, each with its position in the value, in the order of the value. */
  entries: { option: T; index: number }[];
}

/**
 * Divides the given chosen values into the blocks of their groups, in the order of the groups, or
 * answers `null` where the options are not grouped.
 *
 * <p>Each value names its group by its index into the groups of the state (`Option.group`), the
 * same list the options name their groups in, so an option copied into the value keeps its group. A
 * group without a chosen value has no block; a value naming no group stands in the last block,
 * without heading. Within a block, the values keep their order in the value.</p>
 *
 * @param values the chosen values
 * @param groups the groups of the state
 */
export function valueBlocks<T extends OptionDescriptor>(values: readonly T[], groups: OptionGroups): ValueBlock<T>[] | null {
  if (!groups || groups.length === 0) return null;
  const byGroup = new Map<number, ValueBlock<T>>();
  values.forEach((option, index) => {
    const group = option.group != null && option.group < groups.length ? option.group : groups.length;
    let block = byGroup.get(group);
    if (!block) {
      block = { group, label: groups[group]?.label || undefined, entries: [] };
      byGroup.set(group, block);
    }
    block.entries.push({ option, index });
  });
  return [...byGroup.values()].sort((a, b) => a.group - b.group);
}

/** The class of the unit of the heading of a group of values and the first value of the group. */
const GROUP_LEAD_CLASS = 'tl-select__values-lead';

/**
 * The heading of a group of values together with the first value of the group, in the read-only
 * list ({@link OptionValues}) and among the chips of a field being edited.
 *
 * <p>Heading and first value form one unit (`tl-select__values-lead`) that does not break, so a
 * heading never stands alone at the end of a line, apart from its values. Without heading - the
 * group of the values belonging to no group - the first value stands as it is.</p>
 *
 * @param label the heading, absent for the group without heading
 * @param children the first value of the group
 */
export function ValuesLead({ label, children }: { label?: string; children: React.ReactNode }) {
  if (!label) return <>{children}</>;
  return (
    <span className={GROUP_LEAD_CLASS}>
      <span className={GROUP_HEADING_CLASS}>{label + HEADING_SEPARATOR}</span>
      {children}
    </span>
  );
}

/**
 * Separates two groups of values: in a list with room it starts a new line for the next group, in a
 * single line it is the text "; ".
 */
export function ValuesBreak() {
  return <span className={GROUP_SEPARATOR_CLASS}>{GROUP_SEPARATOR}</span>;
}

/**
 * The chosen values of a choice field that is not editable, in the list of the design system
 * (`tl-select__values`).
 *
 * <p>Each value is the part `FieldValue`, the one read-only value: the image of the option ahead
 * of its label, a value with a color role as a pill of that role. A value the application displays
 * somewhere (`link`) is a link leading there. Two values shown as plain text are separated by a
 * comma, which follows the value before it, so that they do not run into each other; a pill is set
 * apart by its own outline. A value with nothing to show, neither a label nor an image (e.g. an
 * object that has no name yet), is left out together with its separator. An empty choice shows an empty list - the label of the
 * empty option is an affordance of editing and would mislead here.</p>
 *
 * <p>Every control showing the chosen values of a choice field draws them through this list, also
 * in a customer component library, which draws the parts.</p>
 *
 * <p>In a single line (`singleLine`), the values are one text that ends with an ellipsis where the
 * room ends. The list directly in a table cell always stands in a single line, by the rules of the
 * design system.</p>
 *
 * <p>Where the options of the field are grouped (`groups`, the groups of the values), the values
 * stand group by group in the order of the groups: the heading of a group (`tl-select__values-heading`,
 * ending in ": ") followed by its values, the heading and the first value in one unit that does not
 * break (`tl-select__values-lead`, see ValuesLead), the group of the values without group last and without
 * heading. Heading and values stay children of the list, so that a value is drawn as without groups.
 * Two groups are separated by `tl-select__values-break`: in a single line it is the text "; ", in a
 * list with room it starts a new line for the next group.</p>
 *
 * @param id the ID of the list, the control ID of the field
 * @param className further classes, e.g. the result of rootClassName
 * @param value the chosen values
 * @param groups the groups of the state (`groups`), each value naming its group by its index;
 *        absent or empty where the options are not grouped
 * @param onGoto leads to the place the value of the given option is displayed at; without it no value
 *        is a link
 * @param singleLine whether the values stand in a single line
 */
export function OptionValues({
  id,
  className,
  value,
  groups,
  onGoto,
  singleLine,
}: {
  id?: string;
  className?: string;
  value: OptionDescriptor[];
  groups?: OptionGroups;
  onGoto?: (optionValue: string) => void;
  singleLine?: boolean;
}) {
  const FieldValue = usePart('FieldValue');
  const shown = value.filter(option => option.label || option.image);

  /** Renders the given value. */
  const renderValue = (option: OptionDescriptor) => {
    const goto = option.link && onGoto ? () => onGoto(option.value) : undefined;
    return (
      <FieldValue text={option.label} icon={option.image} colorRole={option.colorRole as ColorRole | undefined}
        onClick={goto} />
    );
  };

  /**
   * Renders the given values, separated where two of them are plain text; the first one together
   * with the given heading of their group.
   */
  const renderValues = (values: OptionDescriptor[], heading?: string) => values.map((option, n) => (
    <React.Fragment key={option.value}>
      {n > 0 && !values[n - 1].colorRole && !option.colorRole
        && <span className={SEPARATOR_CLASS}>{VALUE_SEPARATOR}</span>}
      {n === 0 ? <ValuesLead label={heading}>{renderValue(option)}</ValuesLead> : renderValue(option)}
    </React.Fragment>
  ));

  const blocks = valueBlocks(shown, groups);
  const content = blocks
    ? blocks.map((block, n) => (
      <React.Fragment key={block.group}>
        {n > 0 && <ValuesBreak />}
        {renderValues(block.entries.map(entry => entry.option), block.label)}
      </React.Fragment>
    ))
    : renderValues(shown);
  return (
    <span id={id} className={[VALUES_CLASS, singleLine && SINGLE_LINE_CLASS, className].filter(Boolean).join(' ')}>
      {content}
    </span>
  );
}
