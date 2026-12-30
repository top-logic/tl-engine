/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.docs;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.docs.DevDocs;
import com.top_logic.basic.docs.DocNode;
import com.top_logic.basic.docs.DocTree;
import com.top_logic.basic.docs.DocTreeCache;
import com.top_logic.basic.docs.HelpDocs;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.routing.RouteEncoding;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.docs.DevDocsPage;
import com.top_logic.layout.view.docs.DocsFunctions;

/**
 * Tests for {@link DocsFunctions}: the contents with the home page, the search filter of the tree,
 * the chapter of an entry, the URL
 * key, the lookup of entries and files in the documentation of a given entry, and the help in the
 * user's language with the fallback to the default language.
 */
public class TestDocsFunctions extends TestCase {

	private static final String HELP = HelpDocs.HELP_DIR.substring(1) + "/";

	private Path _dir;

	private DocTree _tree;

	private DocNode _root;

	private FileManager _fileManager;

	/** The class loader the developer documentation is read with, open while the files are read. */
	private URLClassLoader _loader;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = Files.createTempDirectory("docs");
		Path classes = _dir.resolve("classes");
		write(classes, DevDocs.DOCS_DIR + "/views/index.md", "# Views\n");
		write(classes, DevDocs.DOCS_DIR + "/views/basics.md", "# Basics\n\nThe fill contract.\n\n![Fill](fill.png)\n");
		write(classes, DevDocs.DOCS_DIR + "/views/fill.png", "fill-image");
		write(classes, DevDocs.DOCS_DIR + "/views/deep/nested.md", "# Nested\n\nPinned columns.\n");
		write(classes, DevDocs.DOCS_DIR + "/access.md", "# Access\n");
		_loader = new URLClassLoader(new URL[] { classes.toUri().toURL() }, null);
		_tree = devDocs();
		_root = _tree.getRoot();

		Path webapp = _dir.resolve("webapp");
		write(webapp, HELP + "en/index.md", "# Help\n\nWelcome.\n");
		write(webapp, HELP + "en/start.md", "# Getting started\n\n![Screen](screen.png)\n");
		write(webapp, HELP + "en/screen.png", "en-screen");
		write(webapp, HELP + "en/views/index.md", "# Views\n");
		write(webapp, HELP + "en/views/tables.md", "# Tables\n");
		write(webapp, HELP + "de/start.md", "# Erste Schritte\n\n![Bildschirm](screen.png)\n");
		write(webapp, HELP + "de/screen.png", "de-screen");
		_fileManager = MultiFileManager.createMultiFileManager(webapp);
	}

	@Override
	protected void tearDown() throws Exception {
		_loader.close();
		try (var files = Files.walk(_dir)) {
			files.sorted((a, b) -> b.compareTo(a)).forEach(p -> p.toFile().delete());
		}
		super.tearDown();
	}

	/**
	 * The search keeps the articles containing all words and the chapters above them.
	 */
	public void testChildren() {
		DocNode views = _tree.find("views");
		assertEquals(List.of("access", "views"), names(DocsFunctions.children(_root, "")));
		assertEquals(List.of("views"), names(DocsFunctions.children(_root, "PINNED columns")));
		assertEquals(List.of("views/deep"), names(DocsFunctions.children(views, "pinned")));
		assertEquals(List.of(), names(DocsFunctions.children(_root, "pinned nothing")));
		assertEquals(List.of(), names(DocsFunctions.children("no entry", "")));
	}

	/**
	 * The contents start with the home page, followed by the chapters and pages of the top level.
	 */
	public void testContentsStartWithHomePage() {
		DocNode help = help(Locale.ENGLISH).getRoot();
		assertEquals(List.of("", "start", "views"), names(DocsFunctions.contents(help, "")));
		assertEquals(List.of("", "start", "views"), names(DocsFunctions.contents(help, null)));
	}

	/**
	 * The window names the file an entry is read from, none for a chapter without introduction, for
	 * no entry and for something else.
	 */
	public void testSource() {
		String source = source(_tree.find("views/basics"));
		assertTrue(source, source.endsWith(DevDocs.DOCS_DIR + "/views/basics.md"));
		assertNull("Without introduction.", source(_tree.find("views/deep")));
		assertNull("No entry.", source(null));
		assertNull("No documentation.", source("views/basics"));
	}

	private static String source(Object page) {
		return DevDocsPage.source(InputValues.of(List.of(DevDocsPage.PAGE), page));
	}

	/**
	 * The search finds the home page by its own text only, not by the text of a page below it.
	 */
	public void testContentsSearch() {
		DocNode help = help(Locale.ENGLISH).getRoot();
		assertEquals("Only on the home page.", List.of(""), names(DocsFunctions.contents(help, "WELCOME help")));
		assertEquals("Only on a page of a chapter.", List.of("views"), names(DocsFunctions.contents(help, "tables")));
		assertEquals("Not all words on one page.", List.of(), names(DocsFunctions.contents(help, "welcome tables")));
	}

	/**
	 * A documentation without home page has no entry for it, one that does not exist has no contents.
	 */
	public void testContentsWithoutHomePage() {
		assertNull(_root.getText());
		assertEquals(List.of("access", "views"), names(DocsFunctions.contents(_root, "")));
		assertEquals(List.of("views"), names(DocsFunctions.contents(_root, "pinned")));
		assertEquals(List.of(), names(DocsFunctions.contents(null, "")));
	}

	/**
	 * The chapter of an entry.
	 */
	public void testParent() {
		DocNode basics = _tree.find("views/basics");
		assertEquals("views", DocsFunctions.parent(basics).getName());
		assertNull(DocsFunctions.parent(_root));
	}

	/**
	 * The URL key of an entry is a single path segment.
	 */
	public void testRouteKey() {
		DocNode nested = _tree.find("views/deep/nested");
		assertEquals("views~deep~nested", DocsFunctions.routeKey(nested));
		assertNull(DocsFunctions.routeKey(null));
	}

	/**
	 * The home page has a URL key of its own, which tells it from no entry.
	 */
	public void testRouteKeyOfHomePage() {
		String key = DocsFunctions.routeKey(_root);
		assertEquals(DocsFunctions.ROOT_ROUTE_KEY, key);
		assertSame(_root, DocsFunctions.byRouteKey(key, _tree.find("views/basics")));
		for (DocNode entry : _tree.entries()) {
			assertFalse(entry.getName(), key.equals(DocsFunctions.routeKey(entry)));
		}
		assertEquals("Unchanged in a URL.", key, RouteEncoding.encodeSegment(key));
	}

	/**
	 * The URL key of each name leads back to the name, whatever separators the name contains
	 * itself, and no two names share a key.
	 */
	public void testRouteKeyOfNameWithSeparator() throws Exception {
		List<String> names = List.of("~", "~~", "~0", "~~0", "a~b", "a/b", "a~", "~a", "a~/b", "a/~b", "a~/~b", "a/0",
			"a~0", "a/~0", "a~~/0/~~");
		Path webapp = _dir.resolve("separators");
		for (String name : names) {
			write(webapp, HELP + "en/" + name + ".md", "# Page\n");
		}
		DocNode help = HelpDocs
			.load(MultiFileManager.createMultiFileManager(webapp), HelpDocs.languages(Locale.ENGLISH)).getRoot();
		Set<String> keys = new HashSet<>(Set.of(DocsFunctions.ROOT_ROUTE_KEY));
		for (String name : names) {
			DocNode page = DocsFunctions.get(name, help);
			String key = DocsFunctions.routeKey(page);
			assertTrue("Key of its own: " + name + " -> " + key, keys.add(key));
			assertSame(name, page, DocsFunctions.byRouteKey(key, help));
			assertFalse("A single segment: " + key, key.contains("/"));
			assertEquals("Unchanged in a URL.", key, RouteEncoding.encodeSegment(key));
		}
	}

	/**
	 * An entry read before its file was edited shows the current text, in the help and in the
	 * developer documentation; an entry whose file is gone shows none.
	 */
	public void testEditedEntry() throws Exception {
		DocNode start = DocsFunctions.get("start", help(Locale.ENGLISH).getRoot());
		DocNode access = _tree.find("access");
		DocNode nested = _tree.find("views/deep/nested");

		write(_dir.resolve("webapp"), HELP + "en/start.md", "# First steps\n\nEdited help.\n");
		write(_dir.resolve("classes"), DevDocs.DOCS_DIR + "/access.md", "# Access control\n\nEdited article.\n");
		write(_dir.resolve("classes"), DevDocs.DOCS_DIR + "/added.md", "# Added\n");
		Files.delete(_dir.resolve("classes").resolve(DevDocs.DOCS_DIR + "/views/deep/nested.md"));
		Thread.sleep(DocTreeCache.DEFAULT_CHECK_INTERVAL + 100);

		assertEquals("First steps", DocsFunctions.title(start));
		assertTrue(DocsFunctions.html(start).contains("Edited help."));
		assertEquals("Access control", DocsFunctions.title(access));
		assertTrue(DocsFunctions.html(access).contains("Edited article."));
		assertEquals(List.of("access", "added", "views"), names(DocsFunctions.contents(_root, "")));
		assertNotNull(DocsFunctions.get("added", access));

		assertNull(DocsFunctions.html(nested));
		assertNull(DocsFunctions.title(nested));
		assertEquals(List.of(), names(DocsFunctions.children(nested, "")));
	}

	/**
	 * A link without a name, and a view naming its help page that way, lead to the home page.
	 */
	public void testLinkToHomePage() {
		DocNode help = help(Locale.ENGLISH).getRoot();
		assertSame(help, DocsFunctions.get("", help));
		assertSame(help, DocsFunctions.get("doc:", help));
	}

	/**
	 * An entry is looked up in the documentation of the given entry, whichever entry of it is
	 * given.
	 */
	public void testLookupInTheGivenDocumentation() {
		DocNode nested = _tree.find("views/deep/nested");
		assertSame(nested, DocsFunctions.get("views/deep/nested", _root));
		assertSame(nested, DocsFunctions.get("doc:views/deep/nested#section", _tree.find("access")));
		assertSame(nested, DocsFunctions.byRouteKey("views~deep~nested", _tree.find("views")));
		assertSame(nested, DocsFunctions.byRouteKey(DocsFunctions.routeKey(nested), nested));

		DocNode help = help(Locale.ENGLISH).getRoot();
		assertEquals("Tables", DocsFunctions.get("views/tables", help).getTitle());
		assertNull("Not part of the developer documentation.", DocsFunctions.get("views/tables", _root));
		assertNull("Not part of the help.", DocsFunctions.byRouteKey("views~deep~nested", help));

		assertNull(DocsFunctions.get("views/missing", _root));
		assertNull(DocsFunctions.get(null, _root));
		assertNull("No documentation to look in.", DocsFunctions.get("views", null));
		assertNull("No documentation to look in.", DocsFunctions.get("views", "views"));
		assertNull(DocsFunctions.byRouteKey("", _root));
		assertNull(DocsFunctions.byRouteKey(null, _root));
	}

	/**
	 * The HTML of an entry refers to its images by their keys, by which they are found in the
	 * documentation of any of its entries.
	 */
	public void testResource() throws IOException {
		DocNode basics = _tree.find("views/basics");
		String html = DocsFunctions.html(basics);
		assertTrue(html, html.contains(ReactHtmlControl.RESOURCE_ATTRIBUTE + "=\"views/fill.png\""));

		assertEquals("fill-image", content(DocsFunctions.resource(basics, "views/fill.png")));
		assertEquals("fill-image", content(DocsFunctions.resource(_root, "views/fill.png")));

		assertNull("Missing.", DocsFunctions.resource(basics, "views/missing.png"));
		assertNull("Relative to the root, not to the entry.", DocsFunctions.resource(basics, "fill.png"));
		assertNull("Outside the documentation.", DocsFunctions.resource(basics, "../classes/x.png"));
		assertNull("A folder is no file.", DocsFunctions.resource(basics, "views"));
		assertNull(DocsFunctions.resource(basics, null));
		assertNull("No documentation.", DocsFunctions.resource("views/basics", "views/fill.png"));
		assertNull("No documentation.", DocsFunctions.resource(null, "views/fill.png"));
	}

	/**
	 * The help is shown in the user's language; each page and image missing there is taken from
	 * the default language.
	 */
	public void testHelpLanguageFallback() throws IOException {
		DocTree help = help(Locale.GERMAN, Locale.ENGLISH);

		DocNode start = DocsFunctions.get("start", help.getRoot());
		assertEquals("Erste Schritte", start.getTitle());
		assertEquals("de-screen", content(DocsFunctions.resource(start, "screen.png")));
		assertEquals("Tables", DocsFunctions.get("views/tables", start).getTitle());
		assertEquals("Help", help.getRoot().getTitle());
		assertEquals(List.of("start", "views"), names(DocsFunctions.children(help.getRoot(), "")));

		DocTree english = help(Locale.ENGLISH, Locale.ENGLISH);
		assertEquals("Getting started", DocsFunctions.get("start", english.getRoot()).getTitle());
		assertEquals("en-screen", content(DocsFunctions.resource(english.getRoot(), "screen.png")));
	}

	/**
	 * Each language is read once, in order of preference.
	 */
	public void testHelpLanguages() {
		assertEquals(List.of("de", "en"), HelpDocs.languages(Locale.GERMANY, null, Locale.ENGLISH, Locale.GERMAN));
		assertEquals(List.of("en"), HelpDocs.languages(Locale.US, Locale.UK));
	}

	/**
	 * An application without help pages in the requested languages has no help.
	 */
	public void testNoHelp() {
		assertFalse(HelpDocs.isEmpty(help(Locale.GERMAN)));
		assertTrue(HelpDocs.isEmpty(help(Locale.FRENCH)));
		assertTrue(HelpDocs.isEmpty(HelpDocs.load(MultiFileManager.createMultiFileManager(_dir.resolve("classes")),
			HelpDocs.languages(Locale.ENGLISH))));
	}

	private DocTree help(Locale... locales) {
		return HelpDocs.load(_fileManager, HelpDocs.languages(locales));
	}

	private DocTree devDocs() {
		return DocTreeCache.INSTANCE.get(List.of(DevDocs.source(_loader)));
	}

	private static List<String> names(List<DocNode> docs) {
		return docs.stream().map(DocNode::getName).toList();
	}

	private static String content(BinaryData data) throws IOException {
		assertNotNull(data);
		try (InputStream in = data.getStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static void write(Path dir, String path, String content) throws IOException {
		Path file = dir.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.UTF_8);
	}

}
