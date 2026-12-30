import {
  React, useTLState, useTLCommand, TLChild, FillBarrier, rootClassName, ThemeIcon, StateBadge, ICON_EXPAND, sectionFocusTarget,
  useEntryFocus,
} from 'tl-react-bridge';
import type { TLCellProps, SideRailSectionsStateJson } from 'tl-react-bridge';

const { useRef } = React;

/** Command of a click on the header of a section; the server's `ReactSideRailControl.TOGGLE_SECTION_COMMAND`. */
export const CMD_TOGGLE_SECTION = 'toggleSection';

/** Argument naming the section; the server's `ReactSideRailControl.NAME_ARG`. */
export const ARG_NAME = 'name';

/**
 * Encodes a section name into a fragment of an element ID: letters, digits and `-` are kept, every
 * other character is written as `_<hex code>_`.
 */
function idFragment(name: string): string {
  return name.replace(/[^A-Za-z0-9-]/g, ch => '_' + ch.codePointAt(0)!.toString(16) + '_');
}

/**
 * The style of a section with a `maxHeight`: it takes the height of its content up to that height
 * instead of a share of the column, which the other expanded sections divide among themselves
 * (side-rail.css). `undefined` for a section without one.
 */
function sectionStyle(maxHeight: number | undefined): React.CSSProperties | undefined {
  return maxHeight && maxHeight > 0 ? { flex: '0 1 auto', maxHeight: `${maxHeight}px` } : undefined;
}

/**
 * The column of a side rail: its sections stacked, each with a header that expands and collapses
 * it (design system: tl-side-rail). The state is described by SideRailSectionsStateJson.
 *
 * The header shows the label and the badge of the section. The content of a collapsed section stays
 * mounted and hidden, so that it keeps what the user did there and keeps reporting its badge. A
 * `headless` section has no header and is always expanded: its content brings a title bar of its
 * own, the section is named by its label.
 */
const TLSideRailSections: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<SideRailSectionsStateJson>>();
  const command = useTLCommand();
  const sections = (state.sections ?? []).filter((section) => !section.hidden);

  // A section that disappears with the focus hands it to the section now at its place, else to the last one.
  const root = useRef<HTMLDivElement | null>(null);
  const entryFocus = useEntryFocus(controlId, root, sections.map((section) => section.name ?? ''), (index) => {
    const shown = root.current?.querySelectorAll<HTMLElement>(':scope > .tl-side-rail__section');
    const section = shown?.[Math.min(index, shown.length - 1)];
    return section ? section.querySelector<HTMLElement>(':scope > .tl-side-rail__header') ?? sectionFocusTarget(section) : null;
  });

  return (
    <div id={controlId} ref={root} {...entryFocus} className={rootClassName(state, 'tl-side-rail__sections')}>
      {sections.map((section) => {
        const headless = section.headless === true;
        const expanded = headless || section.expanded === true;
        const id = `${controlId}-${idFragment(section.name ?? '')}`;
        const style = sectionStyle(section.maxHeight);
        if (headless) {
          // The content brings a title bar of its own; the section is always expanded.
          return (
            <section
              key={section.name}
              className="tl-side-rail__section"
              data-tl-state="headless"
              aria-label={section.label}
              style={style}
            >
              <div id={`${id}-body`} className="tl-side-rail__body tl-region">
                {section.content ? (
                  <FillBarrier>
                    <TLChild control={section.content} />
                  </FillBarrier>
                ) : null}
              </div>
            </section>
          );
        }
        return (
          <section key={section.name} className="tl-side-rail__section" style={style}>
            <button
              type="button"
              id={`${id}-header`}
              className="tl-side-rail__header tl-type-body-strong"
              aria-expanded={expanded}
              aria-controls={`${id}-body`}
              onClick={() => void command(CMD_TOGGLE_SECTION, { [ARG_NAME]: section.name })}
            >
              <ThemeIcon encoded={ICON_EXPAND} className="tl-icon-sm tl-side-rail__chevron" />
              <span className="tl-side-rail__label">{section.label}</span>
              {section.badge ? <>{' '}<StateBadge badge={section.badge} alone={false} /></> : null}
            </button>
            <div
              id={`${id}-body`}
              className="tl-side-rail__body tl-region"
              role="region"
              aria-labelledby={`${id}-header`}
              hidden={!expanded}
            >
              {section.content ? (
                <FillBarrier>
                  <TLChild control={section.content} />
                </FillBarrier>
              ) : null}
            </div>
          </section>
        );
      })}
    </div>
  );
};

export default TLSideRailSections;
