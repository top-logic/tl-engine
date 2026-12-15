/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import java.io.IOException;

import com.top_logic.ai.core.citation.LinkMarkers;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.model.TLObject;

/**
 * A reference to an object in a representation for a language model, in the form in which the
 * tools of the agent name an object: its label and its identifier.
 *
 * <p>
 * In an HTML fragment, the reference is a link to <code>tl:</code> followed by the
 * {@link ReadFilter#idOf(TLObject) identifier} of the object, which the conversion to <i>Markdown</i>
 * keeps as <code>[label](tl:id)</code>. As a {@link CharSequence}, e.g. when added to a string in
 * TL-Script, it is this <i>Markdown</i> link itself. This is the citation syntax of the answers, see
 * {@link LinkMarkers}.
 * </p>
 *
 * <p>
 * An object the reader may not discover is masked: the reference shows the placeholder of a masked
 * value and neither the label nor the identifier of the object.
 * </p>
 */
public final class AgentReference implements HTMLFragment, CharSequence {

	private final String _label;

	private final String _id;

	private final String _markdown;

	private AgentReference(String label, String id) {
		_label = label;
		_id = id;
		_markdown = id == null ? escape(label) : "[" + escape(label) + "](" + LinkMarkers.OBJECT_SCHEME + id + ")";
	}

	/**
	 * The reference to the given object as the given reader sees it.
	 *
	 * <p>
	 * A discoverable object is put on the reading list of the run, so that the answer may cite it, see
	 * {@link ReadFilter#shown(TLObject, String...)}.
	 * </p>
	 *
	 * @param reader
	 *        The rights of the reader.
	 * @param obj
	 *        The object to refer to.
	 * @return The reference; a masked reference if the reader may not discover the object.
	 */
	public static AgentReference of(ReadFilter reader, TLObject obj) {
		String id = ReadFilter.idOf(obj);
		if (id == null || !reader.canDiscover(obj)) {
			return masked();
		}
		ReadFilter.shown(obj);
		return new AgentReference(MetaLabelProvider.INSTANCE.getLabel(obj), id);
	}

	/**
	 * The reference to an object the reader may not discover.
	 */
	public static AgentReference masked() {
		return new AgentReference(MaskedValues.placeholder(), null);
	}

	/**
	 * Whether this reference stands for an object the reader may not discover.
	 */
	public boolean isMasked() {
		return _id == null;
	}

	@Override
	public void write(DisplayContext context, TagWriter out) throws IOException {
		if (_id == null) {
			out.writeText(_label);
			return;
		}
		out.beginBeginTag(HTMLConstants.ANCHOR);
		out.writeAttribute(HTMLConstants.HREF_ATTR, LinkMarkers.OBJECT_SCHEME + _id);
		out.endBeginTag();
		out.writeText(_label);
		out.endTag(HTMLConstants.ANCHOR);
	}

	@Override
	public int length() {
		return _markdown.length();
	}

	@Override
	public char charAt(int index) {
		return _markdown.charAt(index);
	}

	@Override
	public CharSequence subSequence(int start, int end) {
		return _markdown.subSequence(start, end);
	}

	@Override
	public String toString() {
		return _markdown;
	}

	/**
	 * The given text with every character escaped that <i>Markdown</i> would take for markup.
	 */
	private static String escape(String text) {
		if (text == null) {
			return "";
		}
		StringBuilder result = new StringBuilder(text.length() + 8);
		for (int n = 0, cnt = text.length(); n < cnt; n++) {
			char ch = text.charAt(n);
			switch (ch) {
				case '\\', '[', ']', '|', '*', '_', '`', '<', '>':
					result.append('\\');
					break;
				default:
					break;
			}
			result.append(ch);
		}
		return result.toString();
	}
}
