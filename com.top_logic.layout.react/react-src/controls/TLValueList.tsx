import { React, FILES_TRANSFER_TYPE, useTLState, useUpload, useI18N, useListReorder, reorderState, usePendingValue, moveItem, useFocusAfterRemove, TLChild, rootClassName, stateAttr, useFieldLabelProps, useElementLabel, FieldLabelContext, ICON_ADD, ICON_REMOVE, ICON_HANDLE, usePart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { showsValueOnly } from './form/fieldState';
import { isFull } from './form/valueCount';
import { chipFocusTargets } from './chip/chipFocus';

const I18N_KEYS = {
  'js.valueList.add': 'Add a value',
  'js.valueList.addFiles': 'Add files',
  'js.uploading': 'Uploading…',
  'js.valueList.remove': 'Remove this value',
  'js.valueList.move': 'Move this value',
};

/** Appends an empty value. */
const CMD_ADD_ELEMENT = 'addElement';

/** Drops the value the `key` argument names. */
const CMD_REMOVE_ELEMENT = 'removeElement';

/** Moves the value the `key` argument names to the position the `targetIndex` argument names. */
const CMD_MOVE_ELEMENT = 'moveElement';

/**
 * Argument of {@link CMD_REMOVE_ELEMENT} and {@link CMD_MOVE_ELEMENT}: the id of the control of the value
 * to work on, see `ListedValueArguments#KEY`. A position would name another value where the list of the
 * server has changed meanwhile.
 */
const ARG_KEY = 'key';

/** Argument of {@link CMD_MOVE_ELEMENT}: the position the moved value ends up at. */
const ARG_TARGET_INDEX = 'targetIndex';

/** The multipart field name of an uploaded file, see `UploadSupport#FILE_PART`. */
const FILE_PART = 'file';

/**
 * The text between two values. It is written out rather than drawn by the style sheet, so that the
 * values can be copied and searched as the text they read as. Where the values stand on lines of
 * their own, the line break separates them and the style sheet hides this text.
 */
const SEPARATOR = ', ';

/** Marks the row of a value, see {@link chipFocusTargets}. */
const VALUE_ROW_ATTR = 'data-value-row';

/** The control of one value. */
interface ValueElement {
  controlId: string;
}

/** The values of a list without any, shared so that it keeps its identity. */
const NO_ELEMENTS: ValueElement[] = [];

function shownElements(state: Record<string, unknown>): ValueElement[] {
  return (state.elements as ValueElement[] | null | undefined) ?? NO_ELEMENTS;
}

function keyOf(element: ValueElement): string {
  return element.controlId;
}

/**
 * The values of a field holding several of them, each drawn by the control of its own value type.
 *
 * State shape:
 * - elements: ChildDescriptor[] - one control per value, in value order
 * - layout: 'inline' | 'block' - values read as one text, or one value per line
 * - editable: boolean - whether the values can be changed
 * - disabled: boolean - whether the field that is not editable shows its rows as while edited, inactive
 * - ordered: boolean - whether the order of the values is part of the value, so the user arranges it
 * - upload: boolean - whether values are added by uploading files rather than as empty values
 * - accept: string - the file types the file picker offers (HTML accept attribute); absent: all
 * - placeholder: string - shown while the edited list has no value: the values the field inherits
 * - maxCount: number - the maximum number of values (0: none); at the maximum, the list offers no
 *   further value, neither by its add button nor by dropping files
 *
 * While the field is only displayed, the values follow each other with a separator between them
 * ('inline') or each on a line of its own ('block', for a value that is a text of several lines).
 * The separator is written between two values in either layout; which of the two is read - the
 * separator or the line break - the style sheet decides, so that a display granting the list a
 * single line can fall back on the separator. While the field is edited, every value takes a row
 * with the button that removes it, and a further button below appends an empty value.
 *
 * Where values are added by uploading files, the button appending a value opens a file picker
 * selecting several files instead, and files dropped onto the edited list are uploaded as well; the
 * server appends one value for each file.
 *
 * Where the order is part of the value, each row starts with a handle that moves the value: by
 * dragging the row by that handle to where the value belongs, or with Alt + arrow key while the
 * handle has the focus.
 *
 * A removed or moved value is shown as such at once; after the server has answered, its list applies,
 * also where it refused the edit.
 *
 * The edited values are a group named by the label of the field, and so is the input of each value
 * (useElementLabel).
 *
 * A disabled field shows the rows of an edited one, with the buttons that remove and append a value
 * natively `disabled` and without the handles (see showsValueOnly).
 */
const TLValueList: React.FC<TLCellProps> = ({ controlId }) => {
  const labelProps = useFieldLabelProps(controlId, controlId);
  const elementLabel = useElementLabel(controlId);
  const state = useTLState();
  const { uploading, upload } = useUpload();
  const t = useI18N(I18N_KEYS);
  const Button = usePart('Button');

  const { value: elements, edit, editOnServer } = usePendingValue(shownElements);
  const block = state.layout === 'block';
  const editable = state.editable !== false;
  const disabled = state.disabled === true;
  // A single value has nowhere to move to.
  const arrangeable = editable && state.ordered === true && elements.length > 1;
  const uploads = state.upload === true;
  const accept = (state.accept as string | null) ?? '';
  const full = isFull(elements.length, state.maxCount);

  const [fileDragOver, setFileDragOver] = React.useState(false);
  const fileInputRef = React.useRef<HTMLInputElement | null>(null);

  const doUpload = React.useCallback((files: FileList | File[]) => {
    upload(Array.from(files, file => ({ name: FILE_PART, file, fileName: file.name })));
  }, [upload]);

  const handleFileChange = (event: React.ChangeEvent<HTMLInputElement>) => {
    if (event.target.files) {
      doUpload(event.target.files);
    }
    // Reset, so that the same file can be selected again.
    event.target.value = '';
  };

  // Files are dropped while the list takes uploads; a value of the list dragged to another position
  // is no file drag and goes to the arranging gesture. While an upload runs, the list refuses files
  // itself: a drop target enclosing it must not take what was meant for the list.
  const takesFileDrop = uploads && editable && !disabled && !full;
  const isFileDrag = (event: React.DragEvent) => event.dataTransfer.types.includes(FILES_TRANSFER_TYPE);

  const cls = block ? 'tl-value-list tl-value-list--block' : 'tl-value-list';

  const move = React.useCallback((index: number, targetIndex: number) => {
    const key = keyOf(elements[index]);
    edit(CMD_MOVE_ELEMENT, moveItem(elements, index, targetIndex, keyOf),
      moved => ({ [ARG_KEY]: key, [ARG_TARGET_INDEX]: moved.findIndex(element => keyOf(element) === key) }));
  }, [elements, edit]);

  // The row of a removed value vanishes with its focused button: the focus goes to the remove button of the
  // neighbour, without any to the button appending a value.
  const rootRef = React.useRef<HTMLDivElement | null>(null);
  const noteRemoval = useFocusAfterRemove(
    elements,
    () => chipFocusTargets(rootRef.current, VALUE_ROW_ATTR),
    () => rootRef.current?.querySelector('button'),
  );

  const remove = (index: number, button: Element) => {
    const key = keyOf(elements[index]);
    noteRemoval(index, button);
    edit(CMD_REMOVE_ELEMENT, values => values.filter(element => keyOf(element) !== key), () => ({ [ARG_KEY]: key }));
  };

  // A value is edited in a text field, so the row is picked up by its handle rather than anywhere:
  // a row that is draggable throughout would drag itself when text within it is selected. Alt + arrow
  // on the handle moves it by keyboard, and the focus stays on the handle of the value (the common
  // hook, 3b §8).
  const reorder = useListReorder({ axis: 'vertical', onMove: move, enabled: arrangeable, handle: true, count: elements.length,
    keyOf: index => keyOf(elements[index]) });

  if (showsValueOnly(state)) {
    return (
      <span id={controlId} className={rootClassName(state, cls)}>
        {elements.map((element, index) => (
          <React.Fragment key={keyOf(element)}>
            {index > 0 && <span className="tl-select__separator">{SEPARATOR}</span>}
            <span className="tl-value-list__item">
              <TLChild control={element} />
            </span>
          </React.Fragment>
        ))}
      </span>
    );
  }

  const handleDragOver = (event: React.DragEvent) => {
    if (!takesFileDrop || !isFileDrag(event)) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    event.dataTransfer.dropEffect = uploading ? 'none' : 'copy';
    setFileDragOver(!uploading);
  };

  const handleDragLeave = (event: React.DragEvent) => {
    // Moving over a row inside the list leaves the list element as well; only leaving the list
    // itself ends the hovering.
    if (event.currentTarget.contains(event.relatedTarget as Node | null)) {
      return;
    }
    setFileDragOver(false);
  };

  const handleDrop = (event: React.DragEvent) => {
    if (takesFileDrop && isFileDrag(event)) {
      event.preventDefault();
      event.stopPropagation();
      setFileDragOver(false);
      if (!uploading) {
        doUpload(event.dataTransfer.files);
      }
      return;
    }
    reorder.containerProps.onDrop?.(event);
  };

  const addLabel = uploads ? (uploading ? t['js.uploading'] : t['js.valueList.addFiles']) : t['js.valueList.add'];

  return (
    <div ref={rootRef} id={controlId} {...labelProps} role="group" className={rootClassName(state, cls)}
      data-tl-state={stateAttr(fileDragOver && 'dragover')}
      onDragOver={handleDragOver} onDragLeave={handleDragLeave} onDrop={handleDrop}>
      {elements.length === 0 && typeof state.placeholder === 'string' && state.placeholder !== '' && (
        <span className="tl-text" data-tl-tone="placeholder">{state.placeholder}</span>
      )}
      {elements.map((element, index) => {
        return (
          <div key={keyOf(element)} className="tl-value-list__row" {...{ [VALUE_ROW_ATTR]: '' }}
            data-tl-state={reorderState(reorder.itemState(index))} {...reorder.itemProps(index)}>
            {arrangeable && (
              <Button
                label={t['js.valueList.move']}
                image={ICON_HANDLE}
                display="icon-only"
                appearance="ghost"
                small
                {...reorder.handleProps(index)}
              />
            )}
            <span className="tl-value-list__item">
              <FieldLabelContext.Provider value={elementLabel(element.controlId)}>
                <TLChild control={element} />
              </FieldLabelContext.Provider>
            </span>
            <Button
              label={t['js.valueList.remove']}
              image={ICON_REMOVE}
              display="icon-only"
              appearance="ghost"
              small
              disabled={disabled}
              onClick={event => remove(index, event.currentTarget)}
            />
          </div>
        );
      })}
      {uploads && (
        <input
          ref={fileInputRef}
          type="file"
          multiple
          accept={accept || undefined}
          onChange={handleFileChange}
          style={{ display: 'none' }}
        />
      )}
      {!full && <Button
        label={addLabel}
        image={ICON_ADD}
        display="icon-only"
        appearance="ghost"
        small
        disabled={disabled}
        busy={uploading}
        onClick={() => {
          // The part drops the press of a busy button; a replaced part may not, so the field checks itself.
          if (uploading) return;
          if (uploads) {
            fileInputRef.current?.click();
          } else {
            editOnServer(CMD_ADD_ELEMENT, {});
          }
        }}
      />}
      {arrangeable && reorder.announcer}
    </div>
  );
};

export default TLValueList;
