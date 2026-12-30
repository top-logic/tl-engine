import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { React, registerPart } from 'tl-react-bridge';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { Editor } from '@tiptap/core';
import StarterKit from '@tiptap/starter-kit';
import WysiwygToolbar from './WysiwygToolbar';
// The parts the toolbar is drawn with, as the controls of the bridge register them.
import ButtonPart from '../../../com.top_logic.layout.react/react-src/controls/button/ButtonPart';
import MenuTriggerPart from '../../../com.top_logic.layout.react/react-src/controls/button/MenuTriggerPart';
import DividerPart from '../../../com.top_logic.layout.react/react-src/controls/divider/DividerPart';

registerPart('Button', ButtonPart);
registerPart('MenuTrigger', MenuTriggerPart);
registerPart('Divider', DividerPart);
// The field of the link popup, which stays closed here.
registerPart('TextInput', () => null);

// The hooks of @tiptap/react reach a React of their own in the test (CommonJS, past the alias of the
// bridge); a toolbar drawn once needs no subscription, only the selected state.
vi.mock('@tiptap/react', () => ({
  useEditorState: ({ editor, selector }: { editor: Editor | null; selector: (context: { editor: Editor | null }) => unknown }) =>
    selector({ editor }),
}));

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so
  // that the DOM observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await Promise.resolve();
});

describe('WysiwygToolbar', () => {
  let container: HTMLDivElement;
  let root: Root;
  let editor: Editor;

  beforeEach(() => {
    globalThis.IS_REACT_ACT_ENVIRONMENT = true;
    container = document.createElement('div');
    document.body.appendChild(container);
    root = createRoot(container);
  });

  afterEach(async () => {
    React.act(() => root.unmount());
    editor.destroy();
    container.remove();
    await Promise.resolve();
  });

  /** The names of the menu triggers of the toolbar, for the text at the start of `html`. */
  async function triggerNames(html: string): Promise<(string | null)[]> {
    editor = new Editor({ extensions: [StarterKit.configure({ link: false, trailingNode: false })], content: html });
    editor.commands.setTextSelection(1);
    await React.act(async () => root.render(<WysiwygToolbar controlId="editor" editor={editor} sourceMode={false} toolbar={null} />));
    return Array.from(container.querySelectorAll('[aria-haspopup="menu"]'), (trigger) => trigger.getAttribute('aria-label'));
  }

  it('names the heading level at the cursor in the trigger of the paragraph format', async () => {
    expect(await triggerNames('<h2>Title</h2>')).toContain('Heading: Heading 2');
  });

  it('names the paragraph in the trigger of the paragraph format', async () => {
    expect(await triggerNames('<p>Text</p>')).toContain('Heading: Paragraph');
  });

  it('names the list kind at the cursor, and none outside a list', async () => {
    expect(await triggerNames('<ul><li><p>Item</p></li></ul>')).toContain('Lists: Bullet list');
    React.act(() => root.unmount());
    editor.destroy();
    root = createRoot(container);
    expect(await triggerNames('<p>Text</p>')).toContain('Lists');
  });
});
