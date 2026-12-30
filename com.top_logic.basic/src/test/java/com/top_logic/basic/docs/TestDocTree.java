/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * Tests for {@link DocTree} read through a {@link FileManagerDocSource}: overlays of the web
 * application, the fallback to another language per file, resources of the articles, and the
 * {@link DocTreeCache}.
 */
public class TestDocTree extends TestCase {

	private static final String LINK_ATTRIBUTE = "data-tl-link";

	private static final String HELP = "WEB-INF/help/";

	private static final String EN = HELP + "en/";

	private static final String DE = HELP + "de/";

	private static final String RESOURCE_ATTRIBUTE = "data-tl-resource";

	private Path _dir;

	private Path _app;

	private Path _module;

	private FileManager _fileManager;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = Files.createTempDirectory("doc-tree");
		_app = Files.createDirectories(_dir.resolve("app"));
		_module = Files.createDirectories(_dir.resolve("module"));

		write(_module, EN + "index.md", "---\ndescription: The help.\n---\n# Help\n");
		write(_module, EN + "views/index.md", "---\ndescription: The views.\n---\n# Views\n");
		write(_module, EN + "views/basics.md", "---\ndescription: Basics.\n---\n# Basics\n\n## Fill\n");
		write(_module, EN + "views/tables.md", """
			---
			description: Tables.
			---
			# Tables

			![Table](shot.png) ![None](missing.png) ![Web](https://top-logic.com/logo.png)
			[report](files/report%20one.pdf), [up](../../secret.txt), [basics](basics.md#fill),
			[the chapter](index.md), [no page](other.md), [all basics](doc:views/basics).
			""");
		write(_module, EN + "views/shot.png", "en-image");
		write(_module, EN + "views/files/report one.pdf", "report");
		write(_module, HELP + "secret.txt", "secret");

		write(_module, DE + "views/tables.md", "---\ndescription: Tabellen.\n---\n# Tabellen\n\n![Tabelle](shot.png)\n");
		write(_module, DE + "views/shot.png", "de-image");

		write(_app, EN + "views/basics.md", "---\ndescription: Basics.\n---\n# Application basics\n\n## Fill\n");

		_fileManager = MultiFileManager.createMultiFileManager(_app, _module);
	}

	@Override
	protected void tearDown() throws Exception {
		try (var files = Files.walk(_dir)) {
			files.sorted((a, b) -> b.compareTo(a)).forEach(p -> p.toFile().delete());
		}
		super.tearDown();
	}

	/**
	 * A file of the application replaces the file of the same path of a module.
	 */
	public void testOverlay() {
		DocTree tree = DocTree.load(List.of(source(EN)));
		assertEquals(List.of("views"), names(tree.getRoot().getChildren()));
		assertEquals("Help", tree.getRoot().getTitle());

		DocNode basics = tree.find("views/basics");
		assertEquals("Application basics", basics.getTitle());
		assertEquals("/" + EN + "views/basics.md", basics.getSource());
		assertSame(tree, basics.getTree());
		assertNull(tree.find("views/missing"));
	}

	/**
	 * Each article, chapter introduction and resource falls back to the next language on its own.
	 */
	public void testLanguageFallback() throws IOException {
		DocTree tree = DocTree.load(List.of(source(DE), source(EN)));
		assertEquals("Tabellen", tree.find("views/tables").getTitle());
		assertEquals("/" + DE + "views/tables.md", tree.find("views/tables").getSource());
		assertEquals("Application basics", tree.find("views/basics").getTitle());
		assertEquals("Views", tree.find("views").getTitle());
		assertEquals("Help", tree.getRoot().getTitle());

		assertEquals("de-image", content(tree.getResource("views/shot.png")));
		assertEquals("report", content(tree.getResource("views/files/report one.pdf")));
	}

	/**
	 * A relative image or link names a resource next to the article, a relative link to a
	 * Markdown file names its article; targets outside the tree lead nowhere.
	 */
	public void testResources() {
		DocTree tree = DocTree.load(List.of(source(EN)));
		DocNode tables = tree.find("views/tables");

		String html = tree.toHtml(tables, LINK_ATTRIBUTE, RESOURCE_ATTRIBUTE);
		assertTrue(html, html.contains("<img alt=\"Table\" data-tl-resource=\"views/shot.png\" />"));
		assertTrue(html, html.contains("<img alt=\"None\" />"));
		assertTrue(html, html.contains("<img src=\"https://top-logic.com/logo.png\" alt=\"Web\" />"));
		assertTrue(html, html.contains("<a data-tl-resource=\"views/files/report one.pdf\" target=\"_blank\" "
			+ "rel=\"noopener noreferrer\">report</a>"));
		assertTrue(html, html.contains("<a>up</a>"));
		assertTrue(html, html.contains("<a href=\"#fill\" data-tl-link=\"views/basics#fill\">basics</a>"));
		assertTrue(html, html.contains("<a href=\"#\" data-tl-link=\"views\">the chapter</a>"));
		assertTrue(html, html.contains("<a>no page</a>"));
		assertTrue(html, html.contains("<a href=\"#\" data-tl-link=\"views/basics\">all basics</a>"));

		String withoutResources = tree.toHtml(tables, LINK_ATTRIBUTE);
		assertTrue(withoutResources, withoutResources.contains("<img alt=\"Table\" />"));
		assertTrue(withoutResources, withoutResources.contains("<a>report</a>"));
	}

	/**
	 * A resource is found by its path in the tree, never outside of the root folder.
	 */
	public void testResourceLookup() throws IOException {
		DocTree tree = DocTree.load(List.of(source(EN)));
		DocNode tables = tree.find("views/tables");

		assertEquals("views/shot.png", tree.resolve(tables, "shot.png"));
		assertEquals("views/shot.png", tree.resolve(tables, "./../views/shot.png#top"));
		assertEquals("en-image", content(tree.getResource("views/shot.png")));
		assertEquals("en-image", content(tree.getResource("views/files/../shot.png")));

		assertNull("Leaves the root.", tree.resolve(tables, "../../secret.txt"));
		assertNull("Leaves the root.", tree.getResource("../secret.txt"));
		assertNull("Leaves the root.", tree.getResource("views/../../secret.txt"));
		assertNull("Absolute.", tree.resolve(tables, "/" + HELP + "secret.txt"));
		assertNull("Missing.", tree.resolve(tables, "missing.png"));
		assertNull("Missing.", tree.getResource("views/missing.png"));
		assertNull("A folder is no resource.", tree.getResource("views"));
		assertNull(tree.getResource(null));
	}

	/**
	 * The list of the entries of a chapter renders the inline code of their descriptions and leaves
	 * everything else as it is written: a description may name a file pattern or a tag.
	 */
	public void testDescriptions() throws IOException {
		write(_module, EN + "code/index.md", "# Code\n");
		write(_module, EN + "code/a.md",
			"---\ndescription: Calls `<b>` and ``a`b``, x_*.y or *.z of <c>, 1 ` left.\n---\n# A\n");
		write(_module, EN + "code/b.md", "---\ndescription: # No *heading*.\n---\n# B\n");
		DocTree tree = DocTree.load(List.of(source(EN)));

		String html = tree.toHtml(tree.find("code"), LINK_ATTRIBUTE);
		assertTrue(html, html.contains(
			" - Calls <code>&lt;b&gt;</code> and <code>a`b</code>, x_*.y or *.z of &lt;c&gt;, 1 ` left.</li>"));
		assertTrue(html, html.contains(" - # No *heading*.</li>"));
	}

	/**
	 * The check reports missing images and links leading nowhere.
	 */
	public void testCheck() {
		DocTree tree = DocTree.load(List.of(source(EN)));
		assertEquals(List.of(
			"/" + EN + "views/tables.md: missing image: missing.png",
			"/" + EN + "views/tables.md: link to a file outside the documentation: ../../secret.txt",
			"/" + EN + "views/tables.md: link to a file outside the documentation: other.md"),
			tree.check(tree.entries()));
	}

	/**
	 * The cache reads a tree again only after a file has changed.
	 */
	public void testCache() throws IOException {
		DocTreeCache cache = new DocTreeCache(0);
		List<DocSource> sources = List.of(source(DE), source(EN));
		DocTree tree = cache.get(sources);
		assertSame("Nothing changed.", tree, cache.get(List.of(source(DE), source(EN))));

		write(_module, DE + "views/tables.md", "---\ndescription: Tabellen.\n---\n# Geänderte Tabellen\n");
		DocTree changed = cache.get(sources);
		assertNotSame(tree, changed);
		assertEquals("Geänderte Tabellen", changed.find("views/tables").getTitle());

		write(_module, DE + "views/basics.md", "# Grundlagen\n");
		DocTree added = cache.get(sources);
		assertNotSame(changed, added);
		assertEquals("Grundlagen", added.find("views/basics").getTitle());
		assertSame(added, cache.get(sources));

		DocTreeCache throttled = new DocTreeCache(60 * 60 * 1000);
		DocTree first = throttled.get(sources);
		write(_module, DE + "views/basics.md", "# Grundlagen geändert\n");
		assertSame("Not checked within the interval.", first, throttled.get(sources));
	}

	private FileManagerDocSource source(String root) {
		return new FileManagerDocSource(_fileManager, "/" + root);
	}

	private static String content(BinaryData data) throws IOException {
		assertNotNull(data);
		try (InputStream in = data.getStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static List<String> names(List<DocNode> docs) {
		return docs.stream().map(DocNode::getName).toList();
	}

	private static void write(Path dir, String path, String content) throws IOException {
		Path file = dir.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.UTF_8);
	}

}
