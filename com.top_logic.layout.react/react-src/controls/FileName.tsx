import { React, TOOLTIP_WHEN_ATTR, VisibleText, WHEN_TRUNCATED, tooltipProps } from 'tl-react-bridge';

/** The extension a file name ends with, its dot included. */
const EXTENSION = /\.[^.\s]{1,10}$/;

/**
 * The name of a file in its row, on one line: where it does not fit, its middle is cut off with an
 * ellipsis and its extension stays, so that two files differing in their kind only can be told apart.
 *
 * <p>The tooltip of a cut-off name is the whole name. An invisible character of the name shows as its
 * code (see `VisibleText`), so that a name cannot pretend another extension.</p>
 */
const FileName: React.FC<{ name: string }> = ({ name }) => {
  const extension = EXTENSION.exec(name)?.[0] ?? '';
  const stem = name.slice(0, name.length - extension.length);
  return (
    <span className="tl-file__name">
      {stem !== '' && (
        <span className="tl-file__stem" {...tooltipProps(name)} {...{ [TOOLTIP_WHEN_ATTR]: WHEN_TRUNCATED }}>
          <VisibleText text={stem} />
        </span>
      )}
      {extension !== '' && <span className="tl-file__extension"><VisibleText text={extension} /></span>}
    </span>
  );
};

export default FileName;
