/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.docs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.docs.DevDocs;
import com.top_logic.basic.docs.DocNode;
import com.top_logic.basic.docs.DocTree;
import com.top_logic.basic.docs.DocTreeCache;
import com.top_logic.basic.docs.HelpDocs;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions presenting a documentation ({@link DocTree}) to a human reader, e.g. as a
 * tree of chapters and articles beside the selected article.
 *
 * <p>
 * The documentations differ in their roots: the developer documentation of the modules
 * ({@link DevDocs}) and the help of the application for its users ({@link HelpDocs}). All other
 * functions take a chapter or an article, which knows the documentation it belongs to.
 * </p>
 *
 * <p>
 * An entry stands for its name in its documentation: its title, its text and its entries are those
 * the files have now, also if the files were changed since the entry was read, see
 * {@link DocTreeCache}. An entry whose file is gone has none of them.
 * </p>
 */
@ScriptPrefix("docs")
public class DocsFunctions extends TLScriptFunctions {

	/** Character standing for the {@code /} of an entry name in its {@link #routeKey(Object) URL key}. */
	public static final char ROUTE_SEPARATOR = '~';

	/**
	 * The {@link #routeKey(Object) URL key} of the root of a documentation, whose name is empty and
	 * would leave no segment in a URL.
	 */
	public static final String ROOT_ROUTE_KEY = "" + ROUTE_SEPARATOR;

	/**
	 * What stands for a {@link #ROUTE_SEPARATOR} an entry name contains itself in its
	 * {@link #routeKey(Object) URL key}.
	 *
	 * @implNote Two separators in a row stand for no name otherwise, since the segments of a name are
	 *           not empty. The third character tells a separator in front of the escape from one
	 *           behind it.
	 */
	private static final String ESCAPED_SEPARATOR = "" + ROUTE_SEPARATOR + ROUTE_SEPARATOR + '0';

	/**
	 * The root of the developer documentation.
	 *
	 * @return The root chapter, whose entries are the top-level chapters and articles.
	 */
	@Label("Root of the developer documentation")
	@SideEffectFree
	public static DocNode devRoot() {
		return DevDocs.load().getRoot();
	}

	/**
	 * The root of the help of the application, in the language of the current user.
	 *
	 * <p>
	 * Each page, chapter introduction and image missing in the user's language is taken from the
	 * default language of the application.
	 * </p>
	 *
	 * @return The root chapter, whose entries are the top-level chapters and pages; {@code null} if
	 *         the application has no help.
	 */
	@Label("Root of the help")
	@SideEffectFree
	public static DocNode helpRoot() {
		DocTree help = HelpDocs.load();
		return HelpDocs.isEmpty(help) ? null : help.getRoot();
	}

	/**
	 * Whether the application has a help for the current user.
	 *
	 * @return Whether {@link #helpRoot()} has a help to show.
	 */
	@Label("Help exists")
	@SideEffectFree
	public static boolean hasHelp() {
		return !HelpDocs.isEmpty(HelpDocs.load());
	}

	/**
	 * The top level of the table of contents of a documentation: its home page, followed by its
	 * chapters and articles.
	 *
	 * @param root
	 *        The root of the documentation, whose text is the home page.
	 * @param search
	 *        Words that an article must all contain in its title, its description or its text,
	 *        ignoring case; a chapter is included if its introduction or one of its articles is, the
	 *        home page only if it contains the words itself. Empty for all entries.
	 * @return The root, if it has a text, followed by its chapters and articles; empty for no
	 *         documentation.
	 */
	@Label("Contents of a documentation")
	@SideEffectFree
	public static List<DocNode> contents(Object root, String search) {
		DocNode doc = current(root);
		if (doc == null) {
			return List.of();
		}
		List<DocNode> result = new ArrayList<>();
		if (containsAll(doc, words(search))) {
			result.add(doc);
		}
		result.addAll(children(doc, search));
		return result;
	}

	/**
	 * The chapters and articles of a chapter of a documentation.
	 *
	 * @param node
	 *        A chapter, e.g. the root of the documentation.
	 * @param search
	 *        Words that an article must all contain in its title, its description or its text,
	 *        ignoring case; a chapter is included if its introduction or one of its articles is.
	 *        Empty for all chapters and articles.
	 * @return The chapters and articles of the given chapter, empty for an article.
	 */
	@Label("Entries of a documentation chapter")
	@SideEffectFree
	public static List<DocNode> children(Object node, String search) {
		DocNode doc = current(node);
		if (doc == null) {
			return List.of();
		}
		List<String> words = words(search);
		List<DocNode> result = new ArrayList<>();
		for (DocNode child : doc.getChildren()) {
			if (matches(child, words)) {
				result.add(child);
			}
		}
		return result;
	}

	/**
	 * The chapter a chapter or an article of a documentation belongs to.
	 *
	 * @param node
	 *        A chapter or an article.
	 * @return The chapter, {@code null} for the root of the documentation.
	 */
	@Label("Chapter of a documentation entry")
	@SideEffectFree
	public static DocNode parent(Object node) {
		return node instanceof DocNode doc ? doc.getParent() : null;
	}

	/**
	 * The chapter or article of a documentation a link names.
	 *
	 * @param link
	 *        The name of a chapter or an article, optionally with the scheme {@code doc:} in front
	 *        and a section anchor behind, e.g. {@code view-layer/basics#spacing-model}.
	 * @param context
	 *        A chapter or an article of the documentation to look in, e.g. its root.
	 * @return The chapter or article, {@code null} if the documentation has none of that name.
	 */
	@Label("Documentation entry")
	@SideEffectFree
	public static DocNode get(String link, Object context) {
		if (link == null || !(context instanceof DocNode doc)) {
			return null;
		}
		return currentTree(doc).find(link);
	}

	/**
	 * The title of a chapter or an article of a documentation: the heading of its text.
	 *
	 * @param node
	 *        A chapter or an article.
	 * @return The title, {@code null} for no entry.
	 */
	@Label("Title of a documentation entry")
	@SideEffectFree
	public static String title(Object node) {
		DocNode doc = current(node);
		return doc == null ? null : doc.getTitle();
	}

	/**
	 * Where the file of a chapter or an article of a documentation comes from, e.g. to find it in
	 * the sources.
	 *
	 * @param node
	 *        A chapter or an article.
	 * @return Where the file is read from, e.g. the module and the path of the file on the class
	 *         path ({@code tl-layout-view: META-INF/tl-docs/view-layer/tables.md}) or the path of
	 *         the file in the web application ({@code /WEB-INF/help/en/start.md}); {@code null} for
	 *         a chapter without introduction.
	 */
	@Label("Source of a documentation entry")
	@SideEffectFree
	public static String source(Object node) {
		DocNode doc = current(node);
		return doc == null ? null : doc.getSource();
	}

	/**
	 * The key of a chapter or an article of a documentation in a URL.
	 *
	 * <p>
	 * The key is the name with {@value #ROUTE_SEPARATOR} in place of each {@code /}, so that it is a
	 * single segment of a URL path; an encoded slash is refused by many servlet containers. The key
	 * of the root, which has no name, is {@value #ROOT_ROUTE_KEY}. A {@value #ROUTE_SEPARATOR} in the
	 * name itself is escaped, so that no two entries share a key.
	 * </p>
	 *
	 * @param node
	 *        A chapter or an article.
	 * @return The key, {@code null} for no entry.
	 *
	 * @see #byRouteKey(String, Object)
	 */
	@Label("URL key of a documentation entry")
	@SideEffectFree
	public static String routeKey(Object node) {
		if (!(node instanceof DocNode doc)) {
			return null;
		}
		return toRouteKey(doc.getName());
	}

	/**
	 * The chapter or article of a documentation a URL key names.
	 *
	 * @param key
	 *        A key as computed by {@link #routeKey(Object)}.
	 * @param context
	 *        A chapter or an article of the documentation to look in, e.g. its root.
	 * @return The chapter or article, {@code null} if the documentation has none of that key.
	 */
	@Label("Documentation entry by its URL key")
	@SideEffectFree
	public static DocNode byRouteKey(String key, Object context) {
		if (key == null || key.isEmpty()) {
			return null;
		}
		return get(fromRouteKey(key), context);
	}

	/**
	 * The URL key of the entry with the given name.
	 *
	 * @see #fromRouteKey(String)
	 */
	private static String toRouteKey(String name) {
		if (name.isEmpty()) {
			return ROOT_ROUTE_KEY;
		}
		return name.replace(String.valueOf(ROUTE_SEPARATOR), ESCAPED_SEPARATOR).replace('/', ROUTE_SEPARATOR);
	}

	/**
	 * The name of the entry with the given URL key.
	 *
	 * @see #toRouteKey(String)
	 */
	private static String fromRouteKey(String key) {
		if (key.equals(ROOT_ROUTE_KEY)) {
			return "";
		}
		return Arrays.stream(key.split(Pattern.quote(ESCAPED_SEPARATOR), -1))
			.map(part -> part.replace(ROUTE_SEPARATOR, '/'))
			.collect(Collectors.joining(String.valueOf(ROUTE_SEPARATOR)));
	}

	/**
	 * A chapter or an article of a documentation as HTML.
	 *
	 * <p>
	 * A link to another entry carries its name for an {@code <html>} element following such links,
	 * an image or a link to a file of the documentation carries the key of the file for an
	 * {@code <html>} element delivering it with {@link #resource(Object, String)}.
	 * </p>
	 *
	 * @param node
	 *        A chapter or an article.
	 * @return The HTML source: the text and, for a chapter, the list of its entries; {@code null}
	 *         for no entry.
	 *
	 * @see DocTree#toHtml(DocNode, String, String)
	 */
	@Label("Documentation entry as HTML")
	@SideEffectFree
	public static String html(Object node) {
		DocNode doc = current(node);
		if (doc == null) {
			return null;
		}
		return doc.getTree().toHtml(doc, ReactHtmlControl.LINK_ATTRIBUTE, ReactHtmlControl.RESOURCE_ATTRIBUTE);
	}

	/**
	 * A file of a documentation an entry shows or links to, e.g. an image.
	 *
	 * @param node
	 *        A chapter or an article of the documentation the file belongs to.
	 * @param key
	 *        The key of the file, as the {@link #html(Object) HTML} of an entry names it: its path
	 *        relative to the root of the documentation.
	 * @return The content of the file, {@code null} if the documentation has no such file.
	 */
	@Label("File of a documentation")
	@SideEffectFree
	public static BinaryData resource(Object node, String key) {
		if (!(node instanceof DocNode doc) || key == null) {
			return null;
		}
		return currentTree(doc).getResource(key);
	}

	/**
	 * The entry the documentation has now under the name of the given one, {@code null} for no entry
	 * and if its file is gone.
	 */
	private static DocNode current(Object node) {
		return node instanceof DocNode doc ? currentTree(doc).find(doc.getName()) : null;
	}

	/**
	 * The documentation the given entry belongs to, as its files are now.
	 */
	private static DocTree currentTree(DocNode doc) {
		return DocTreeCache.INSTANCE.get(doc.getTree().getSources());
	}

	private static List<String> words(String search) {
		List<String> result = new ArrayList<>();
		if (search != null) {
			for (String word : search.toLowerCase(Locale.ROOT).split("\\s+")) {
				if (!word.isEmpty()) {
					result.add(word);
				}
			}
		}
		return result;
	}

	private static boolean matches(DocNode node, List<String> words) {
		if (words.isEmpty()) {
			return true;
		}
		if (containsAll(node, words)) {
			return true;
		}
		for (DocNode child : node.getChildren()) {
			if (matches(child, words)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given node has a text and contains all given words itself, whatever the nodes below
	 * it contain.
	 */
	private static boolean containsAll(DocNode node, List<String> words) {
		if (node.getText() == null) {
			return false;
		}
		String content =
			(node.getTitle() + "\n" + node.getDescription() + "\n" + node.getText()).toLowerCase(Locale.ROOT);
		for (String word : words) {
			if (!content.contains(word)) {
				return false;
			}
		}
		return true;
	}

}
