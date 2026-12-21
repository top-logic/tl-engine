package com.top_logic.graphic.flow.data;

/**
 * Alignment of the nodes in a column of a {@link TreeLayout}.
 */
public enum ColumnAlign implements de.haumacher.msgbuf.data.ProtocolEnum {

	/**
	 * All nodes of a column start at the same edge.
	 */
	START("start"),

	/**
	 * The centers of the anchors of all nodes of a column lie on one line. A node without an
	 * anchor of its own is aligned at its own center. The column is as wide as the largest
	 * extent of its nodes before plus the largest extent after that line.
	 */
	ANCHOR("anchor"),

	;

	private final String _protocolName;

	private ColumnAlign(String protocolName) {
		_protocolName = protocolName;
	}

	/**
	 * The protocol name of a {@link ColumnAlign} constant.
	 *
	 * @see #valueOfProtocol(String)
	 */
	@Override
	public String protocolName() {
		return _protocolName;
	}

	/** Looks up a {@link ColumnAlign} constant by it's protocol name. */
	public static ColumnAlign valueOfProtocol(String protocolName) {
		if (protocolName == null) { return null; }
		switch (protocolName) {
			case "start": return START;
			case "anchor": return ANCHOR;
		}
		return START;
	}

	/** Writes this instance to the given output. */
	public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		out.value(protocolName());
	}

	/** Reads a new instance from the given reader. */
	public static ColumnAlign readColumnAlign(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		return valueOfProtocol(in.nextString());
	}
}
