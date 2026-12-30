import { React, useTLState, useTLUpload, rootClassName, usePart, useFileDrop, filesFormData, useKeyboardBinding, useKeyNames, WHOLE_CONTROL, isCommandRunning, runCommandOnce } from 'tl-react-bridge';
import type { TLCellProps, ButtonStateJson } from 'tl-react-bridge';
import { useButtonPresentation } from './button/useButtonPresentation';

/**
 * The state of an upload button: the state of a button and the filter of its file picker.
 */
interface UploadButtonState extends Partial<ButtonStateJson> {
  /** The file types the picker offers (`accept` of the file input); `*` or absent: all. */
  accept?: string;
  /** Whether several files can be picked at once. */
  multiple?: boolean;
}

/**
 * A button that opens a native file picker on click and uploads the selected file(s) directly
 * (no intermediate dialog).
 *
 * <p>The button is drawn by the part {@code Button} and resolved like {@link TLButton}: label,
 * icon, display mode, appearance, tone and size come from the state and the container (a compact
 * toolbar makes it a square icon button if it shows its icon, a menu makes it an entry that shows
 * its label). An explicit tooltip from {@code state.tooltip} - e.g. the reason why the command
 * cannot be executed while the button is disabled - is shown whatever the button displays.</p>
 *
 * <p>Instead of dispatching a server command, a click triggers a hidden
 * {@code <input type="file">} beside the button and POSTs the chosen files as repeated
 * {@code file} parts to the upload endpoint, where the server-side
 * {@code ReactUploadButtonControl} processes them. While the upload runs, the button is busy: it
 * ignores presses but keeps the focus. A press is ignored as well while another control offering the
 * same command ({@code state.commandId}) runs it.</p>
 *
 * <p>Where nothing around the button takes files dropped for its command, the button does
 * ({@link useFileDrop}).</p>
 *
 * <p>A hidden button renders nothing.</p>
 */
const TLUploadButton: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<UploadButtonState>();
  const upload = useTLUpload();
  const fileInputRef = React.useRef<HTMLInputElement | null>(null);
  const [uploading, setUploading] = React.useState(false);
  const fileDrop = useFileDrop(WHOLE_CONTROL);
  const dropping = fileDrop.busy;

  const image = state.image;
  const disabled = state.disabled === true;
  const accept = state.accept;
  const multiple = state.multiple === true;
  const commandId = state.commandId;
  const { appearance, display } = useButtonPresentation({
    image,
    displayMode: state.displayMode,
    appearance: state.appearance,
  });

  const handleClick = React.useCallback(() => {
    if (disabled || uploading || dropping || isCommandRunning(commandId)) return;
    fileInputRef.current?.click();
  }, [disabled, uploading, dropping, commandId]);

  const handleChange = React.useCallback(async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (!files || files.length === 0) return;
    const formData = filesFormData(Array.from(files));
    // Reset so picking the same file(s) again still fires a change event.
    e.target.value = '';
    setUploading(true);
    try {
      await runCommandOnce(commandId, () => upload(formData));
    } finally {
      setUploading(false);
    }
  }, [upload, commandId]);

  // The keyboard gesture of the command opens the file chooser, as it presses any other button.
  useKeyboardBinding(state.keyGesture, () => {
    if (disabled || state.hidden === true) {
      return false;
    }
    handleClick();
    return true;
  }, () => (disabled || state.hidden === true ? null : state.label || state.tooltip));

  const Button = usePart('Button');
  // The button renders again when the names of the keys arrive, which its key hint shows.
  useKeyNames();

  // A hidden button renders nothing: its empty wrapper (e.g. a toolbar item) can then collapse.
  if (state.hidden === true) {
    return null;
  }

  return (
    <span id={controlId} className="tl-upload" data-tl-state={fileDrop.rootState}
      onDragOver={fileDrop.onDragOver} onDragLeave={fileDrop.onDragLeave} onDrop={fileDrop.onDrop}>
      {fileDrop.overlay}
      <input
        ref={fileInputRef}
        type="file"
        accept={accept && accept !== '*' ? accept : undefined}
        multiple={multiple || undefined}
        onChange={handleChange}
        hidden
      />
      <Button
        label={state.label}
        image={image}
        display={display}
        appearance={appearance}
        danger={state.tone === 'danger'}
        small={state.size === 'small'}
        disabled={disabled}
        busy={uploading || dropping}
        tooltip={state.tooltip}
        keyGesture={state.keyGesture || undefined}
        keyHint={state.keyHint === true}
        className={rootClassName(state, state.cssClasses)}
        onClick={handleClick}
      />
    </span>
  );
};

export default TLUploadButton;
