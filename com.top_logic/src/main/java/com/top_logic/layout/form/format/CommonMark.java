/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.format;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.List;
import java.util.Objects;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import com.top_logic.basic.xml.TagWriter;

/**
 * Service class to handle String values in <i>CommonMark</i> syntax.
 * 
 * <p>
 * Besides plain <i>CommonMark</i>, tables in the syntax of <i>GitHub Flavored Markdown</i> are
 * rendered as HTML tables, and its task list items ({@code - [ ] open}, {@code - [x] done}) as list
 * items starting with a read-only (disabled) checkbox.
 * </p>
 * 
 * @see "https://commonmark.org/"
 * @see "https://github.github.com/gfm/#tables-extension-"
 * @see "https://github.github.com/gfm/#task-list-items-extension-"
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CommonMark {

	/**
	 * The syntax extensions understood in addition to plain <i>CommonMark</i>.
	 */
	private static final List<Extension> EXTENSIONS =
		List.of(TablesExtension.create(), TaskListItemsExtension.create());

	/**
	 * The parser is thread-safe and can be shared.
	 */
	private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();

	/**
	 * Renders a {@link String} in common mark syntax to an HTML fragment.
	 * 
	 * <p>
	 * The fragment is the one {@link #writeCommonMark(TagWriter, String)} writes: HTML contained
	 * in the text is escaped, and link and image targets with a scheme that can run a script (such
	 * as <code>javascript:</code>) are dropped. A text that cannot be parsed is rendered as plain
	 * text.
	 * </p>
	 * 
	 * @param value
	 *        The value in <i>CommonMark</i> syntax, not <code>null</code>.
	 * @return The HTML fragment.
	 */
	public static String toHtml(String value) {
		TagWriter out = new TagWriter();
		try {
			writeCommonMark(out, value);
		} catch (IOException ex) {
			// Writing to a string does not fail.
			throw new UncheckedIOException(ex);
		}
		return out.toString();
	}

	/**
	 * Writes a {@link String} in common mark syntax to the given {@link TagWriter}. Contained HTML
	 * is escaped.
	 * 
	 * @see #writeCommonMark(TagWriter, String, boolean)
	 */
	public static void writeCommonMark(TagWriter out, String value) throws IOException {
		writeCommonMark(out, value, true);
	}

	/**
	 * Writes a {@link String} in common mark syntax to the given {@link TagWriter}
	 * 
	 * <p>
	 * Link and image targets with a scheme that can run a script (such as
	 * <code>javascript:</code>) are dropped.
	 * </p>
	 * 
	 * @param out
	 *        {@link TagWriter} to write to.
	 * @param value
	 *        The value in <i>CommonMark</i> syntax to write.
	 * @param escapeHTML
	 *        Whether HTML should be escaped. Note that HTML is only a tag itself, not the text
	 *        between an opening tag and a closing tag. So markup in the text will be parsed as
	 *        normal and is not affected by this option.
	 */
	public static void writeCommonMark(TagWriter out, String value, boolean escapeHTML) throws IOException {
		Objects.requireNonNull(value, "Given value must not be null.");

		Node node;
		try {
			node = PARSER.parse(value);
		} catch (RuntimeException ex) {
			// Value could not be parsed
			out.writeText(value);
			return;
		}
		HtmlRenderer renderer = HtmlRenderer
			.builder()
			.extensions(EXTENSIONS)
			.escapeHtml(escapeHTML)
			.sanitizeUrls(true)
			.build();
		// Ensure that all content is delivered to the internal Writer
		out.flushBuffer();
		Writer internalWriter = out.internalTargetWriter();
		// Render to the internal Writer to avoid quoting of HTML structure.
		renderer.render(node, internalWriter);
	}

}

