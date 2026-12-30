import { React } from 'tl-react-bridge';

/**
 * The key of the object the keyboard continues at in a display: the selected one, otherwise the one selected last while
 * it is still displayed. The selection is dropped when the user goes back from the detail that replaces the list, and
 * the user continues where they were.
 *
 * @param selected The key of the selected object, `undefined` for none.
 * @param isDisplayed Whether the object with the given key is displayed.
 * @returns The key, `undefined` for none: the display is entered at its start.
 */
export function useEntryKey(selected: string | undefined, isDisplayed: (key: string) => boolean): string | undefined {
  const lastRef = React.useRef<string | undefined>(undefined);
  React.useEffect(() => {
    if (selected !== undefined) lastRef.current = selected;
  }, [selected]);
  const key = selected ?? lastRef.current;
  return key !== undefined && isDisplayed(key) ? key : undefined;
}
