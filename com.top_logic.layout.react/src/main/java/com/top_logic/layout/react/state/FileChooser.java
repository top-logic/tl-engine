package com.top_logic.layout.react.state;

/**
 * What the file chooser of the browser offers that an element opens whose command uploads files.
 *
 * The element passes it with the command it sends (option {@code fileChooser} of the command
 * functions of 'tl-react-bridge'), which opens the chooser and uploads the files the user picks.
 */
public interface FileChooser extends de.haumacher.msgbuf.data.DataObject {

	/**
	 * Creates a {@link com.top_logic.layout.react.state.FileChooser} instance.
	 */
	static com.top_logic.layout.react.state.FileChooser create() {
		return new com.top_logic.layout.react.state.impl.FileChooser_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.FileChooser} type in JSON format. */
	String FILE_CHOOSER__TYPE = "FileChooser";

	/** @see #getAccept() */
	String ACCEPT__PROP = "accept";

	/** @see #isMultiple() */
	String MULTIPLE__PROP = "multiple";

	/**
	 * The file types the chooser offers, the {@code accept} attribute of a file input. Absent: all.
	 */
	String getAccept();

	/**
	 * @see #getAccept()
	 */
	com.top_logic.layout.react.state.FileChooser setAccept(String value);

	/**
	 * Whether several files can be picked at once.
	 */
	boolean isMultiple();

	/**
	 * @see #isMultiple()
	 */
	com.top_logic.layout.react.state.FileChooser setMultiple(boolean value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.FileChooser readFileChooser(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.FileChooser_Impl result = new com.top_logic.layout.react.state.impl.FileChooser_Impl();
		result.readContent(in);
		return result;
	}

}
