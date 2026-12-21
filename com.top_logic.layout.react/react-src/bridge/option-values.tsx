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

/** The class of the separator between two groups of values. */
const GROUP_SEPARATOR_CLASS = 'tl-select__values-break';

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
 * ending in ": ") followed by its values, the group of the values without group last and without
 * heading. Heading and values stay children of the list, so that a value is drawn as without groups.
 * Two groups are separated by `tl-select__values-break`: in a single line it is the text "; ", in a
 * list with room it starts a new line for the next group.</p>
 *
 * @param id the ID of the list, the control ID of the field
 * @param className further classes, e.g. the result of rootClassName
 * @param value the chosen values
 * @param groups the groups of the values (`valueGroups` of the state), each value naming its group
 *        by its index; absent or empty where the options are not grouped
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
  groups?: readonly Partial<DropdownSelectStateJson.OptionGroup>[] | null;
  onGoto?: (optionValue: string) => void;
  singleLine?: boolean;
}) {
  const FieldValue = usePart('FieldValue');
  const shown = value.filter(option => option.label || option.image);

  /** Renders the given values, separated where two of them are plain text. */
  const renderValues = (values: OptionDescriptor[]) => values.map((option, n) => {
    const goto = option.link && onGoto ? () => onGoto(option.value) : undefined;
    return (
      <React.Fragment key={option.value}>
        {n > 0 && !values[n - 1].colorRole && !option.colorRole
          && <span className={SEPARATOR_CLASS}>{VALUE_SEPARATOR}</span>}
        <FieldValue text={option.label} icon={option.image} colorRole={option.colorRole as ColorRole | undefined}
          onClick={goto} />
      </React.Fragment>
    );
  });

  let content: React.ReactNode;
  if (groups && groups.length > 0) {
    const blocks = groups
      .map((group, index) => ({ index, label: group.label, values: shown.filter(option => option.group === index) }))
      .filter(block => block.values.length > 0);
    content = blocks.map((block, n) => (
      <React.Fragment key={block.index}>
        {n > 0 && <span className={GROUP_SEPARATOR_CLASS}>{GROUP_SEPARATOR}</span>}
        {block.label && <span className={GROUP_HEADING_CLASS}>{block.label + HEADING_SEPARATOR}</span>}
        {renderValues(block.values)}
      </React.Fragment>
    ));
  } else {
    content = renderValues(shown);
  }
  return (
    <span id={id} className={[VALUES_CLASS, singleLine && SINGLE_LINE_CLASS, className].filter(Boolean).join(' ')}>
      {content}
    </span>
  );
}
