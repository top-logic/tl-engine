import { React, endsTextSelection, isInteractiveWithin, usePart } from 'tl-react-bridge'

/**
 * The head of content the user shows and hides, built like the head of the engine's form group: a
 * row whose first element is the part `DisclosureToggle`, followed by the free content that says
 * what the content is.
 *
 * The toggle is the control: the one tab stop, named by what pressing it does. A click anywhere
 * else on the row toggles as well, for the mouse, except a click on interactive content in the row
 * (a stop button, a link) and a click that ends a text selection in it.
 */
export function DisclosureHead({
  className,
  expanded,
  label,
  controls,
  onToggle,
  children,
}: {
  /** The class placing the row. */
  className: string
  /** Whether the content is shown. */
  expanded: boolean
  /** What pressing the toggle does, naming the head. */
  label: string
  /** The id of the element holding the content; named by the toggle while the content is shown. */
  controls?: string
  onToggle: () => void
  children: React.ReactNode
}) {
  const DisclosureToggle = usePart('DisclosureToggle')
  return (
    <div
      className={`disclosure-head ${className}`}
      onClick={(event) => {
        if (!isInteractiveWithin(event.target, event.currentTarget) && !endsTextSelection(event.currentTarget)) {
          onToggle()
        }
      }}
    >
      <DisclosureToggle
        expanded={expanded}
        label={label}
        aria-controls={expanded ? controls : undefined}
        onClick={onToggle}
      />
      {children}
    </div>
  )
}
