import React from 'react';
import type { DropdownSelectStateJson } from '../state/control-state';
import type { OptionDescriptor } from './option-values';

/** The orientation laying the options, or their groups, out side by side; any other lays them out one below the other. */
export const ORIENTATION_HORIZONTAL: DropdownSelectStateJson.Orientation = 'horizontal';

/** An option together with its position in the list it was taken from. */
export interface IndexedOption<T extends OptionDescriptor = OptionDescriptor> {
  /** The option. */
  option: T;

  /** The position of the option in the list the blocks are made of. */
  index: number;
}

/**
 * A run of options of one group, shown under the heading of the group.
 */
export interface OptionBlock<T extends OptionDescriptor = OptionDescriptor> {
  /** Identifies the block among the blocks of one list: the index of its group. */
  key: string;

  /** The heading of the block; absent for the group of the options belonging to no group, shown without heading. */
  label?: string;

  /** The options of the block, in the order of the list. */
  entries: IndexedOption<T>[];
}

/**
 * Divides the given options into the blocks of their groups, or answers `null` where the options
 * are not grouped (the state has no groups).
 *
 * <p>The server sends the options of a group next to each other (`DropdownSelectState.groups`,
 * `Option.group`), so a block is a run of consecutive options naming the same group. A list
 * narrowed by a filter keeps this order: a group without a remaining option has no block, so its
 * heading disappears with its options.</p>
 *
 * @param options the options to divide, in the order they are shown in
 * @param groups the groups of the state, absent or empty where the options are not grouped
 */
export function optionBlocks<T extends OptionDescriptor>(
  options: readonly T[],
  groups: readonly Partial<DropdownSelectStateJson.OptionGroup>[] | null | undefined
): OptionBlock<T>[] | null {
  if (!groups || groups.length === 0) return null;
  const blocks: OptionBlock<T>[] = [];
  for (let index = 0; index < options.length; index++) {
    const option = options[index];
    const group = option.group ?? null;
    let current = blocks.length > 0 ? blocks[blocks.length - 1] : null;
    if (current === null || current.key !== String(group)) {
      const label = group === null ? undefined : groups[group]?.label;
      current = { key: String(group), label: label || undefined, entries: [] };
      blocks.push(current);
    }
    current.entries.push({ option, index });
  }
  return blocks;
}

/**
 * The class of the element holding the blocks of grouped options: one below the other, or side by
 * side wrapping onto further lines where the field is laid out horizontally.
 */
export function optionGroupsClass(horizontal: boolean): string {
  return horizontal ? 'tl-option-groups tl-option-groups--horizontal' : 'tl-option-groups';
}

/**
 * Renders one block of grouped options of a choice field shown with all its options (radios,
 * checkboxes, chips, segments): the heading of the group above the element holding the options.
 *
 * <p>A block with heading is a `group` named by its heading, so that a screen reader announces the
 * heading on entering its options; the block of the options belonging to no group has neither
 * heading nor role.</p>
 *
 * @param id the id of the heading, unique on the page
 * @param label the heading, absent for the block without heading
 * @param className the class of the element holding the options, as the field holds them without groups;
 *        absent where the children are such an element themselves, which then stands directly below the heading
 * @param containerRef receives the element holding the options, e.g. the bar of segments scrolling by itself
 * @param onFocus called when an option of the block gets the focus
 */
export function OptionGroupBlock({
  id,
  label,
  className,
  containerRef,
  onFocus,
  children,
}: {
  id: string;
  label?: string;
  className?: string;
  containerRef?: (element: HTMLElement | null) => void;
  onFocus?: (event: React.FocusEvent<HTMLElement>) => void;
  children: React.ReactNode;
}) {
  return (
    <div
      className="tl-option-groups__group"
      role={label ? 'group' : undefined}
      aria-labelledby={label ? id : undefined}
    >
      {label && <span id={id} className="tl-option-groups__label tl-type-label">{label}</span>}
      {className === undefined ? children
        : <div ref={containerRef} className={className} onFocus={onFocus}>{children}</div>}
    </div>
  );
}
