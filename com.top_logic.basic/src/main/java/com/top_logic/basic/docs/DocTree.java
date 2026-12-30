/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.Document;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.xml.TagUtil;


/**
 * A tree of Markdown documents: articles grouped into chapters, read from the files below the root
 * of one or more {@link DocSource}s.
 *
 * <p>
 * An article is a Markdown file ({@value #DOC_SUFFIX}). Its path relative to the root without
 * {@value #DOC_SUFFIX} is the article name, e.g. {@code view-layer/tables} for
 * {@code view-layer/tables.md}. A folder is a chapter grouping the articles in it. A chapter takes
 * its title, description and introduction from an {@value #CHAPTER_FILE} in its folder. Other files
 * (e.g. images) are resources of the articles next to them.
 * </p>
 *
 * <p>
 * The sources are given in order of preference, e.g. the folder of the user's language before the
 * folder of the default language: for each path, the file of the first source that has one wins,
 * so each article, chapter introduction and image falls back to the next source on its own.
 * </p>
 *
 * <p>
 * A file starts with a front matter block whose {@value #DESCRIPTION_KEY} says what the article is
 * about or when to read it, and whose optional {@value #ORDER_KEY} places it among the other
 * entries of its chapter (entries without an order follow those with one, all others are sorted by
 * title):
 * </p>
 *
 * <pre>
 * ---
 * description: Read before writing or changing a .view.xml ...
 * order: 10
 * ---
 *
 * # React view layer
 * </pre>
 *
 * <p>
 * The first top-level heading is the title. A link to another article names it with the
 * {@value #LINK_SCHEME} scheme, followed by the article name relative to the root of the tree and
 * optionally a section anchor: {@code [spacing](doc:view-layer/basics#spacing-model)}. A relative
 * link to the Markdown file of an article ({@code [spacing](basics.md#spacing-model)}) leads to
 * that article as well. A relative link or image to another file ({@code ![](shot.png)}) names a
 * resource of the tree, resolved against the folder of the article.
 * </p>
 *
 * @see DocTreeCache
 */
public final class DocTree {

	/** Scheme of a link to an article, followed by the article name. */
	public static final String LINK_SCHEME = "doc:";

	/** File of a chapter folder describing the chapter. */
	public static final String CHAPTER_FILE = "index.md";

	/** The suffix of the file of an article. */
	public static final String DOC_SUFFIX = ".md";

	/** Front matter key of the description of an article. */
	public static final String DESCRIPTION_KEY = "description";

	/** Front matter key of the position of an article in its chapter. */
	public static final String ORDER_KEY = "order";

	private static final String FRONT_MATTER_DELIMITER = "---";

	private static final String TITLE_PREFIX = "# ";

	private static final char SEPARATOR = '/';

	private static final String PARENT_FOLDER = "..";

	private static final String CURRENT_FOLDER = ".";

	private static final String HREF = "href";

	private static final String SRC = "src";

	private static final String TARGET = "target";

	private static final String TARGET_NEW_WINDOW = "_blank";

	private static final String REL = "rel";

	private static final String REL_DETACHED = "noopener noreferrer";

	private static final String HTTP = "http://";

	private static final String HTTPS = "https://";

	private static final String MAILTO = "mailto:";

	/** The scheme of an absolute URL. */
	private static final Pattern SCHEME = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:.*");

	/** The anchor of a rendered heading. */
	private static final Pattern ANCHOR = Pattern.compile("<h[1-6] id=\"([^\"]*)\"");

	/** A rendered section or subsection heading: level, anchor and content. */
	private static final Pattern SECTION_HEADING = Pattern.compile("<h([23]) id=\"([^\"]*)\">(.*?)</h\\1>");

	private static final List<Extension> EXTENSIONS =
		List.of(TablesExtension.create(), HeadingAnchorExtension.create());

	private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();

	/** Parses a text as a single paragraph, telling where in the text each inline element stands. */
	private static final Parser INLINE_PARSER = Parser.builder().enabledBlockTypes(Set.of())
		.includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build();

	private final List<DocSource> _sources;

	/** The file of each path with the source it is read from: the first source having it. */
	private final Map<String, SourceFile> _files;

	private final DocNode _root;

	private DocTree(List<DocSource> sources, Map<String, SourceFile> files) {
		_sources = sources;
		_files = files;
		_root = new DocNode(this, "", true);
	}

	/**
	 * Reads the tree of the given sources.
	 *
	 * <p>
	 * Each call reads all files; {@link DocTreeCache} keeps a tree until its files change.
	 * </p>
	 *
	 * @param sources
	 *        The sources in order of preference: for each path, the file of the first source
	 *        having one wins.
	 */
	public static DocTree load(List<DocSource> sources) {
		Map<String, SourceFile> files = new LinkedHashMap<>();
		try {
			for (DocSource source : sources) {
				for (DocFile file : source.files().values()) {
					files.putIfAbsent(file.path(), new SourceFile(source, file));
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		DocTree tree = new DocTree(List.copyOf(sources), Collections.unmodifiableMap(files));
		tree.build();
		return tree;
	}

	private void build() {
		Map<String, DocNode> chapters = new HashMap<>();
		chapters.put("", _root);
		for (SourceFile file : _files.values()) {
			String path = file.file().path();
			if (!path.endsWith(DOC_SUFFIX)) {
				continue;
			}
			String folder = folder(path);
			String fileName = path.substring(path.lastIndexOf(SEPARATOR) + 1);
			DocNode chapter = chapter(chapters, folder);
			DocNode node;
			if (fileName.equals(CHAPTER_FILE)) {
				node = chapter;
			} else {
				node = new DocNode(this, path.substring(0, path.length() - DOC_SUFFIX.length()), false);
				chapter.addChild(node);
			}
			parse(node, read(file));
			node.setSource(file.file().module(), file.file().location());
		}
		_root.arrange("");
	}

	private static String read(SourceFile file) {
		BinaryData data = file.source().getData(file.file().path());
		if (data == null) {
			// Removed since it was listed.
			return "";
		}
		try (InputStream in = data.getStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private DocNode chapter(Map<String, DocNode> chapters, String folder) {
		DocNode chapter = chapters.get(folder);
		if (chapter == null) {
			DocNode parent = chapter(chapters, folder(folder));
			chapter = new DocNode(this, folder, true);
			parent.addChild(chapter);
			chapters.put(folder, chapter);
		}
		return chapter;
	}

	private static String folder(String path) {
		int separator = path.lastIndexOf(SEPARATOR);
		return separator < 0 ? "" : path.substring(0, separator);
	}

	/**
	 * The sources this tree was read from, in order of preference.
	 */
	public List<DocSource> getSources() {
		return _sources;
	}

	/**
	 * The root chapter, whose name is empty.
	 */
	public DocNode getRoot() {
		return _root;
	}

	/**
	 * The node of the given name.
	 *
	 * @param name
	 *        An article or chapter name, optionally with the {@value #LINK_SCHEME} scheme in front
	 *        and a section anchor behind ({@code doc:view-layer/basics#spacing-model}).
	 * @return The node, {@code null} if there is none of that name.
	 */
	public DocNode find(String name) {
		String path = name;
		if (path.startsWith(LINK_SCHEME)) {
			path = path.substring(LINK_SCHEME.length());
		}
		int anchor = path.indexOf('#');
		if (anchor >= 0) {
			path = path.substring(0, anchor);
		}
		return findPath(_root, path);
	}

	private static DocNode findPath(DocNode node, String path) {
		if (node.getName().equals(path)) {
			return node;
		}
		for (DocNode child : node.getChildren()) {
			if (path.equals(child.getName()) || (child.isChapter() && path.startsWith(child.getName() + SEPARATOR))) {
				return findPath(child, path);
			}
		}
		return null;
	}

	/**
	 * The chapters and articles of this tree that have a text, in the order of the tree.
	 */
	public List<DocNode> entries() {
		List<DocNode> result = new ArrayList<>();
		collect(_root, result);
		return result;
	}

	private static void collect(DocNode node, List<DocNode> result) {
		if (node.getText() != null) {
			result.add(node);
		}
		for (DocNode child : node.getChildren()) {
			collect(child, result);
		}
	}

	/**
	 * The path of the resource a relative link or image of the given page names.
	 *
	 * @param page
	 *        The article or chapter whose text contains the link, {@code null} for the root
	 *        folder.
	 * @param target
	 *        The link target, e.g. {@code shot.png} or {@code ../images/shot.png}. A section anchor
	 *        or query behind the path is ignored.
	 * @return The path of the resource relative to the root of the tree, {@code null} if the target
	 *         is no relative path, leaves the root folder, or no file of the tree has that path.
	 */
	public String resolve(DocNode page, String target) {
		if (!isRelative(target)) {
			return null;
		}
		String path = normalize(page == null ? "" : page.getFolder(), decode(stripSuffix(target)));
		return path != null && _files.containsKey(path) ? path : null;
	}

	/**
	 * The content of a resource of this tree, e.g. an image shown in an article.
	 *
	 * @param path
	 *        The path of the resource relative to the root of the tree, as
	 *        {@link #resolve(DocNode, String)} gives it.
	 * @return The content from the first source having the file, {@code null} if there is no such
	 *         file or the path leaves the root folder.
	 */
	public BinaryData getResource(String path) {
		if (path == null) {
			return null;
		}
		String normalized = normalize("", path);
		if (normalized == null) {
			return null;
		}
		SourceFile file = _files.get(normalized);
		if (file == null) {
			return null;
		}
		return file.source().getData(normalized);
	}

	/**
	 * The normalized path of the given path relative to the given folder.
	 *
	 * @return The path relative to the root, {@code null} if it leaves the root folder or names no
	 *         file.
	 */
	private static String normalize(String folder, String path) {
		List<String> segments = new ArrayList<>();
		if (!folder.isEmpty()) {
			Collections.addAll(segments, folder.split(String.valueOf(SEPARATOR)));
		}
		for (String segment : path.split(String.valueOf(SEPARATOR))) {
			if (segment.isEmpty() || segment.equals(CURRENT_FOLDER)) {
				continue;
			}
			if (segment.equals(PARENT_FOLDER)) {
				if (segments.isEmpty()) {
					return null;
				}
				segments.remove(segments.size() - 1);
			} else {
				segments.add(segment);
			}
		}
		return segments.isEmpty() ? null : String.join(String.valueOf(SEPARATOR), segments);
	}

	private static String stripSuffix(String target) {
		int end = target.length();
		int anchor = target.indexOf('#');
		if (anchor >= 0) {
			end = anchor;
		}
		int query = target.indexOf('?');
		if (query >= 0 && query < end) {
			end = query;
		}
		return target.substring(0, end);
	}

	private static String decode(String path) {
		try {
			return URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
		} catch (IllegalArgumentException ex) {
			return path;
		}
	}

	/**
	 * The article a relative link to a Markdown file of the given page leads to.
	 *
	 * @return The article name with the section anchor of the link, {@code null} if the link names
	 *         no article of this tree.
	 */
	private String articleLink(DocNode page, String href) {
		if (!isRelative(href)) {
			return null;
		}
		String path = stripSuffix(href);
		if (!path.endsWith(DOC_SUFFIX)) {
			return null;
		}
		String normalized = normalize(page == null ? "" : page.getFolder(), decode(path));
		if (normalized == null) {
			return null;
		}
		String name;
		if (normalized.equals(CHAPTER_FILE) || normalized.endsWith(SEPARATOR + CHAPTER_FILE)) {
			name = folder(normalized);
		} else {
			name = normalized.substring(0, normalized.length() - DOC_SUFFIX.length());
		}
		DocNode target = find(name);
		if (target == null) {
			return null;
		}
		int anchor = href.indexOf('#');
		return anchor < 0 ? name : name + href.substring(anchor);
	}

	/**
	 * Fills the given node from the content of its file.
	 */
	private static void parse(DocNode node, String content) {
		String description = "";
		Integer order = null;
		String body = content;
		List<String> lines = content.lines().toList();
		if (!lines.isEmpty() && lines.get(0).strip().equals(FRONT_MATTER_DELIMITER)) {
			for (int n = 1; n < lines.size(); n++) {
				String line = lines.get(n);
				if (line.strip().equals(FRONT_MATTER_DELIMITER)) {
					body = String.join("\n", lines.subList(n + 1, lines.size())).stripLeading();
					break;
				}
				int colon = line.indexOf(':');
				if (colon > 0) {
					String key = line.substring(0, colon).strip();
					String value = line.substring(colon + 1).strip();
					if (key.equals(DESCRIPTION_KEY)) {
						description = value;
					} else if (key.equals(ORDER_KEY)) {
						try {
							order = Integer.valueOf(value);
						} catch (NumberFormatException ex) {
							// Not a number: the entry is ordered by its title.
						}
					}
				}
			}
		}
		String title = null;
		for (String line : body.lines().toList()) {
			if (line.startsWith(TITLE_PREFIX)) {
				title = plainText(line.substring(TITLE_PREFIX.length()));
				break;
			}
		}
		node.setContent(title, description, order, body);
	}

	/**
	 * The text of the given inline Markdown source without its syntax.
	 */
	private static String plainText(String markdown) {
		StringBuilder result = new StringBuilder();
		PARSER.parse(markdown).accept(new AbstractVisitor() {
			@Override
			public void visit(Text text) {
				result.append(text.getLiteral());
			}

			@Override
			public void visit(Code code) {
				result.append(code.getLiteral());
			}
		});
		return result.toString().strip();
	}

	/**
	 * Renders the {@link DocNode#getDescription() description} of the given chapter or article as
	 * HTML.
	 *
	 * <p>
	 * Inline code is rendered as code. Everything else is displayed as it is written, since a
	 * description names file patterns and tags whose characters have a meaning in Markdown
	 * ({@code messages_*.properties}).
	 * </p>
	 */
	public static String descriptionHtml(DocNode node) {
		String description = node.getDescription();
		StringBuilder html = new StringBuilder();
		INLINE_PARSER.parse(description).accept(new AbstractVisitor() {
			private int _done = 0;

			@Override
			public void visit(Code code) {
				SourceSpan span = code.getSourceSpans().get(0);
				text(span.getInputIndex());
				html.append("<code>").append(TagUtil.encodeXML(code.getLiteral())).append("</code>");
				_done = span.getInputIndex() + span.getLength();
			}

			@Override
			public void visit(Document document) {
				super.visit(document);
				text(description.length());
			}

			private void text(int end) {
				html.append(TagUtil.encodeXML(description.substring(_done, end)));
			}
		});
		return html.toString();
	}

	/**
	 * Renders a chapter or an article as HTML without resources.
	 *
	 * @see #toHtml(DocNode, String, String)
	 */
	public String toHtml(DocNode node, String linkAttribute) {
		return toHtml(node, linkAttribute, null);
	}

	/**
	 * Renders a chapter or an article of this tree as HTML: its text as
	 * {@link #toHtml(String, DocNode, String, String)} renders it, followed for a chapter by the
	 * list of its entries, each with its section number, its title linking to it and its
	 * description. A chapter without text is introduced by its title.
	 *
	 * @param node
	 *        The chapter or article to render.
	 * @param linkAttribute
	 *        The attribute a link to an article carries the article name and section in, for the
	 *        display that follows such links.
	 * @param resourceAttribute
	 *        The attribute a link or an image of a resource of the tree carries the path of the
	 *        resource in, as {@link #resolve(DocNode, String)} gives it, for the display that serves
	 *        the resource and gives the link or image its URL; {@code null} to display links to
	 *        resources as text and to leave out images of the tree.
	 */
	public String toHtml(DocNode node, String linkAttribute, String resourceAttribute) {
		StringBuilder html = new StringBuilder();
		if (node.getText() != null) {
			html.append(toHtml(node.getText(), node, linkAttribute, resourceAttribute));
		} else if (!node.getTitle().isEmpty()) {
			html.append("<h1>").append(TagUtil.encodeXML(node.getTitle())).append("</h1>\n");
		}
		if (node.isChapter() && !node.getChildren().isEmpty()) {
			html.append("<ul>");
			for (DocNode entry : node.getChildren()) {
				html.append("<li><a href=\"#\" ").append(linkAttribute).append("=\"")
					.append(TagUtil.encodeXML(entry.getName())).append("\">")
					.append(TagUtil.encodeXML(entry.getNumber() + " " + entry.getTitle())).append("</a>");
				if (!entry.getDescription().isEmpty()) {
					html.append(" - ").append(descriptionHtml(entry));
				}
				html.append("</li>");
			}
			html.append("</ul>\n");
		}
		return html.toString();
	}

	/**
	 * Renders Markdown source as HTML.
	 *
	 * <p>
	 * Tables are rendered as tables. HTML written in the source is displayed as text. Each heading
	 * carries an anchor, so a link to a section of the article ({@code #section}) works. A link to
	 * an article of this tree ({@code doc:view-layer/basics#spacing-model} or a relative
	 * {@code basics.md#spacing-model}) carries the article name and section in the given link
	 * attribute and the section in its target. A relative link to another file of the tree and a
	 * relative image carry the path of the resource in the given resource attribute and no URL of
	 * their own; the display serving the resource gives them its URL. A link
	 * to an article or file the tree does not contain, and a link to a file outside of it, are
	 * displayed as text, since they lead nowhere in the application; such an image is left without
	 * source. A link to a page outside the tree opens in a window of its own. An article with
	 * several sections gets a table of contents between its introduction and its first section.
	 * </p>
	 *
	 * @param markdown
	 *        The Markdown source.
	 * @param page
	 *        The article or chapter the source belongs to, relative links and images are resolved
	 *        against its folder; {@code null} for the root folder.
	 * @param linkAttribute
	 *        The attribute a link to an article carries the article name and section in, for the
	 *        display that follows such links.
	 * @param resourceAttribute
	 *        The attribute a link or an image of a resource of the tree carries the path of the
	 *        resource in, as {@link #resolve(DocNode, String)} gives it, for the display that serves
	 *        the resource and gives the link or image its URL; {@code null} to display links to
	 *        resources as text and to leave out images of the tree.
	 */
	public String toHtml(String markdown, DocNode page, String linkAttribute, String resourceAttribute) {
		HtmlRenderer renderer = HtmlRenderer.builder()
			.extensions(EXTENSIONS)
			.escapeHtml(true)
			.attributeProviderFactory(context -> (node, tagName, attributes) -> {
				if (node instanceof Link link) {
					linkAttributes(page, link.getDestination(), attributes, linkAttribute, resourceAttribute);
				} else if (node instanceof Image image) {
					imageAttributes(page, image.getDestination(), attributes, resourceAttribute);
				}
			})
			.build();
		return withContents(renderer.render(PARSER.parse(markdown)));
	}

	private void linkAttributes(DocNode page, String href, Map<String, String> attributes, String linkAttribute,
			String resourceAttribute) {
		String articleTarget = null;
		if (href.startsWith(LINK_SCHEME)) {
			if (find(href) != null) {
				articleTarget = href.substring(LINK_SCHEME.length());
			}
		} else {
			articleTarget = articleLink(page, href);
		}
		if (articleTarget != null) {
			int anchor = articleTarget.indexOf('#');
			attributes.put(HREF, anchor < 0 ? "#" : articleTarget.substring(anchor));
			attributes.put(linkAttribute, articleTarget);
		} else if (href.startsWith(LINK_SCHEME)) {
			attributes.remove(HREF);
		} else if (isRelative(href)) {
			String path = resourcePath(page, href, resourceAttribute);
			attributes.remove(HREF);
			if (path != null) {
				attributes.put(resourceAttribute, path);
				attributes.put(TARGET, TARGET_NEW_WINDOW);
				attributes.put(REL, REL_DETACHED);
			}
		} else if (!isResolvable(href)) {
			attributes.remove(HREF);
		} else if (!href.startsWith("#")) {
			// A page outside the tree opens beside it, leaving the article shown.
			attributes.put(TARGET, TARGET_NEW_WINDOW);
			attributes.put(REL, REL_DETACHED);
		}
	}

	private void imageAttributes(DocNode page, String src, Map<String, String> attributes,
			String resourceAttribute) {
		if (isRelative(src)) {
			String path = resourcePath(page, src, resourceAttribute);
			attributes.remove(SRC);
			if (path != null) {
				attributes.put(resourceAttribute, path);
			}
		} else if (!isWebUrl(src)) {
			attributes.remove(SRC);
		}
	}

	/**
	 * The path of the resource the given relative target names, {@code null} if resources are not
	 * displayed or the tree has no such resource.
	 */
	private String resourcePath(DocNode page, String target, String resourceAttribute) {
		if (resourceAttribute == null) {
			return null;
		}
		return resolve(page, target);
	}

	/**
	 * Inserts a table of contents into the given rendered article, between its introduction and
	 * its first section: the sections, the subsections of each nested below it, each linking to its
	 * heading. An article with fewer than two sections gets none.
	 */
	private static String withContents(String html) {
		Matcher headings = SECTION_HEADING.matcher(html);
		StringBuilder contents = new StringBuilder();
		int firstSection = -1;
		int sections = 0;
		boolean inSubsections = false;
		while (headings.find()) {
			boolean section = headings.group(1).equals("2");
			if (section) {
				if (inSubsections) {
					contents.append("</ul>");
					inSubsections = false;
				}
				if (sections > 0) {
					contents.append("</li>");
				} else {
					firstSection = headings.start();
				}
				sections++;
			} else if (sections == 0) {
				// A subsection before the first section belongs to no entry.
				continue;
			} else if (!inSubsections) {
				contents.append("<ul>");
				inSubsections = true;
			}
			contents.append("<li><a href=\"#").append(headings.group(2)).append("\">")
				.append(headings.group(3)).append("</a>");
			if (!section) {
				contents.append("</li>");
			}
		}
		if (sections < 2) {
			return html;
		}
		if (inSubsections) {
			contents.append("</ul>");
		}
		contents.append("</li>");
		return html.substring(0, firstSection)
			+ "<ul>" + contents + "</ul>\n"
			+ html.substring(firstSection);
	}

	/**
	 * Checks the given entries of this tree.
	 *
	 * <p>
	 * An entry needs a description, and each of its links and images must lead somewhere: a link
	 * to another article ({@value #LINK_SCHEME} or a relative path to its Markdown file) to an
	 * article of the tree and, if it names a section, to a heading of that article; a link to a
	 * section ({@code #section}) to a heading of the entry itself; a relative link or image to a
	 * file of the tree. A link to a file outside the tree leads nowhere in the application. A link
	 * in code is text and not checked.
	 * </p>
	 *
	 * @param checked
	 *        The entries to check, e.g. those of one module.
	 * @return A description of each problem found, empty if there is none.
	 */
	public List<String> check(Collection<DocNode> checked) {
		Map<DocNode, Set<String>> anchors = new HashMap<>();
		List<String> problems = new ArrayList<>();
		for (DocNode doc : checked) {
			String where = doc.getSource() == null ? doc.getName() : doc.getSource();
			if (doc.getDescription().isEmpty()) {
				problems.add(where + ": no description in the front matter.");
			}
			PARSER.parse(doc.getText()).accept(new AbstractVisitor() {
				@Override
				public void visit(Link link) {
					String href = link.getDestination();
					if (href.startsWith(LINK_SCHEME)) {
						checkArticle(href, find(href));
					} else if (href.startsWith("#")) {
						if (href.length() > 1 && !anchors(anchors, doc).contains(href.substring(1))) {
							problems.add(where + ": link to a missing section: " + href);
						}
					} else if (isRelative(href) && stripSuffix(href).endsWith(DOC_SUFFIX)) {
						String article = articleLink(doc, href);
						if (article == null) {
							problems.add(where + ": link to a file outside the documentation: " + href);
						} else {
							checkArticle(href, find(article));
						}
					} else if (isRelative(href)) {
						if (resolve(doc, href) == null) {
							problems.add(where + ": link to a file outside the documentation: " + href);
						}
					} else if (!isResolvable(href)) {
						problems.add(where + ": link to a file outside the documentation: " + href);
					}
					visitChildren(link);
				}

				@Override
				public void visit(Image image) {
					String src = image.getDestination();
					if (isRelative(src)) {
						if (resolve(doc, src) == null) {
							problems.add(where + ": missing image: " + src);
						}
					} else if (!isWebUrl(src)) {
						problems.add(where + ": image outside the documentation: " + src);
					}
					visitChildren(image);
				}

				private void checkArticle(String href, DocNode target) {
					String section = section(href);
					if (target == null || target.getText() == null) {
						problems.add(where + ": link to a missing article: " + href);
					} else if (section != null && !anchors(anchors, target).contains(section)) {
						problems.add(where + ": link to a missing section: " + href);
					}
				}
			});
		}
		return problems;
	}

	private static String section(String link) {
		int anchor = link.indexOf('#');
		return anchor < 0 || anchor == link.length() - 1 ? null : link.substring(anchor + 1);
	}

	/** The anchors of the headings of the given entry, as its rendering gives them. */
	private static Set<String> anchors(Map<DocNode, Set<String>> cache, DocNode doc) {
		return cache.computeIfAbsent(doc, x -> {
			Set<String> result = new HashSet<>();
			Matcher id = ANCHOR.matcher(HtmlRenderer.builder().extensions(EXTENSIONS).build()
				.render(PARSER.parse(doc.getText())));
			while (id.find()) {
				result.add(id.group(1));
			}
			return result;
		});
	}

	/**
	 * Whether the given link target is a path relative to the folder of its article.
	 */
	private static boolean isRelative(String href) {
		return href != null && !href.isEmpty() && !href.startsWith("#") && href.charAt(0) != SEPARATOR
			&& !SCHEME.matcher(href).matches();
	}

	private static boolean isWebUrl(String href) {
		return href.startsWith(HTTP) || href.startsWith(HTTPS);
	}

	private static boolean isResolvable(String href) {
		return href != null && (href.startsWith("#") || isWebUrl(href) || href.startsWith(MAILTO));
	}

	/**
	 * A file of the tree with the source it is read from.
	 *
	 * @param source
	 *        The source having the file.
	 * @param file
	 *        The file.
	 */
	private record SourceFile(DocSource source, DocFile file) {
		// Pure data.
	}

}
