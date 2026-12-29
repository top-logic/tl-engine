import { createContext, useContext } from 'react';

/**
 * The `controlId` of the input whose form field offers to reset it, `null` while the field offers no reset.
 *
 * <p>A field holding a value of its own that hides an inherited one offers a reset button beside its input
 * (`FormFieldStateJson.resetLabel`). Emptying the input does the same, so an input drawing a clear button leaves it out
 * while the field offers the reset, see {@link useFieldOffersReset}.</p>
 */
export const FieldResetContext = createContext<string | null>(null);

/**
 * Whether the form field around the control with the given `controlId` offers to reset its value, so that the control
 * shows no clear button of its own. A control nested deeper inside the input of the field, e.g. one value of a list,
 * is not the one that is reset and keeps its clear button.
 */
export function useFieldOffersReset(controlId: string): boolean {
  return useContext(FieldResetContext) === controlId;
}
