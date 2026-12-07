/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.top_logic.build.maven.translate.HelpTranslation.PageState;
import com.top_logic.tools.resources.FileDigest;
import com.top_logic.tools.resources.translate.Translator;

/**
 * Test case for {@link MarkdownTranslation} and {@link HelpTranslation}.
 */
public class TestHelpTranslation {

	private static final String EN = "en";

	private static final String DE = "de";

	private static final String PAGE = String.join("\n",
		"---",
		"description: Read this to learn about orders.",
		"order: 10",
		"---",
		"",
		"# Orders",
		"",
		"An *order* has a **number** and `code_value`, see [the list](doc:lists#first-section)",
		"and ![a screenshot](shot.png \"Title\"). Visit <https://example.com> or",
		"<b>bold</b> text with a\\* star &amp; an entity.",
		"",
		"> Quoted text spanning",
		"> two lines.",
		"",
		"- Item one",
		"- Item `two`",
		"",
		"```java",
		"String text = \"not translated\";",
		"```",
		"",
		"    indented code",
		"",
		"| Name | Value |",
		"|------|-------|",
		"| Cell | `42` |",
		"",
		"<div>HTML block</div>",
		"",
		"[ref]: https://example.com/ref",
		"");

	/** Temporary help folder. */
	@Rule
	public TemporaryFolder _tmp = new TemporaryFolder();

	/**
	 * Translator that writes each word of the text in upper case followed by <code>Z</code>,
	 * leaving the XML markup as it is.
	 */
	static final Translator FAKE = new Translator() {
		private final Pattern _tag = Pattern.compile("<[^>]*>");

		private final Pattern _wordOrEntity = Pattern.compile("&[a-zA-Z#0-9]+;|\\p{L}+");

		@Override
		public String translate(String text, String sourceLanguage, String targetLanguage) {
			StringBuilder result = new StringBuilder();
			Matcher tag = _tag.matcher(text);
			int pos = 0;
			while (tag.find()) {
				result.append(words(text.substring(pos, tag.start())));
				result.append(tag.group());
				pos = tag.end();
			}
			result.append(words(text.substring(pos)));
			return result.toString();
		}

		private String words(String xml) {
			String text = xml.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
			String translated = _wordOrEntity.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
				match.group().startsWith("&") ? match.group() : match.group().toUpperCase() + "Z"));
			return translated.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		}

		@Override
		public List<String> getSupportedLanguages() {
			return List.of(EN, DE);
		}
	};

	/**
	 * Tests that a page assembled from the source of its units is the page itself.
	 */
	@Test
	public void testRoundTrip() {
		MarkdownTranslation page = new MarkdownTranslation(PAGE, Collections.emptySet());
		List<String> problems = new ArrayList<>();
		String result = page.assemble(Collections.emptyList(), List.of(), MarkdownTranslation.KEEP_ANCHORS, problems);
		assertEquals(PAGE, result);
		assertEquals(List.of(), problems);

		String windows = PAGE.replace("\n", "\r\n");
		assertEquals(windows, new MarkdownTranslation(windows, Collections.emptySet())
			.assemble(Collections.emptyList(), List.of(), MarkdownTranslation.KEEP_ANCHORS, problems));
		assertEquals(List.of(), problems);
	}

	/**
	 * Tests which parts of a page are translated.
	 */
	@Test
	public void testTranslation() throws IOException {
		HelpTranslation help = new HelpTranslation(_tmp.getRoot(), EN, new SystemStreamLog());
		MarkdownTranslation page = new MarkdownTranslation(PAGE, Collections.emptySet());
		List<String> translations = help.translateUnits(FAKE, DE, page.getUnits());
		List<String> problems = new ArrayList<>();
		String result = page.assemble(translations, List.of("marker: 1"), MarkdownTranslation.KEEP_ANCHORS, problems);
		assertEquals(List.of(), problems);
		assertEquals(String.join("\n",
			"---",
			"description: READZ THISZ TOZ LEARNZ ABOUTZ ORDERSZ.",
			"order: 10",
			"marker: 1",
			"---",
			"",
			"# ORDERSZ",
			"",
			"ANZ *ORDERZ* HASZ AZ **NUMBERZ** ANDZ `code_value`, SEEZ [THEZ LISTZ](doc:lists#first-section)"
				+ " ANDZ ![AZ SCREENSHOTZ](shot.png \"Title\"). VISITZ <https://example.com> ORZ"
				+ " <b>BOLDZ</b> TEXTZ WITHZ AZ\\* STARZ &amp; ANZ ENTITYZ.",
			"",
			"> QUOTEDZ TEXTZ SPANNINGZ TWOZ LINESZ.",
			"",
			"- ITEMZ ONEZ",
			"- ITEMZ `two`",
			"",
			"```java",
			"String text = \"not translated\";",
			"```",
			"",
			"    indented code",
			"",
			"| NAMEZ | VALUEZ |",
			"|------|-------|",
			"| CELLZ | `42` |",
			"",
			"<div>HTML block</div>",
			"",
			"[ref]: https://example.com/ref",
			""), result);
	}

	/**
	 * Tests that a translation whose markup does not match its source is replaced by the source.
	 */
	@Test
	public void testBrokenTranslation() {
		String content = "Some `code` here.\n\nOther text.\n";
		MarkdownTranslation page = new MarkdownTranslation(content, Collections.emptySet());
		List<String> units = page.getUnits();
		assertEquals(2, units.size());
		List<String> problems = new ArrayList<>();
		String result = page.assemble(List.of("Lost code.", "Anderer Text."), List.of(),
			MarkdownTranslation.KEEP_ANCHORS, problems);
		assertEquals("Some `code` here.\n\nAnderer Text.\n", result);
		assertEquals(1, problems.size());
	}

	/**
	 * Tests that an emphasis spanning two lines is one element of its unit, so that a translation
	 * moving text around it does not split it.
	 */
	@Test
	public void testEmphasisSpanningLines() {
		String content = "- See the page *Effective\n  access* of the list.\n";
		MarkdownTranslation page = new MarkdownTranslation(content, Collections.emptySet());
		assertEquals(List.of("See the page <s i=\"0\">Effective\naccess</s> of the list."), page.getUnits());

		List<String> problems = new ArrayList<>();
		assertEquals(content, page.assemble(Collections.emptyList(), List.of(), MarkdownTranslation.KEEP_ANCHORS,
			problems));
		assertEquals("- Siehe die Seite \u201E*Wirksame Rechte*\u201C der Liste.\n",
			page.assemble(List.of("Siehe die Seite \u201E<s i=\"0\">Wirksame\nRechte</s>\u201C der Liste."),
				List.of(), MarkdownTranslation.KEEP_ANCHORS, problems));
		assertEquals(List.of(), problems);
	}

	/**
	 * Tests that an inline element enclosing text may be split by the translation, while the
	 * source of an atomic element must not be duplicated.
	 */
	@Test
	public void testSplitElement() {
		String content = "Add a *rule delivering it* and `code`.\n";
		MarkdownTranslation page = new MarkdownTranslation(content, Collections.emptySet());
		assertEquals(List.of("Add a <s i=\"0\">rule delivering it</s> and <x i=\"1\"/>."), page.getUnits());

		List<String> problems = new ArrayList<>();
		assertEquals("Füge eine *Regel* hinzu, *die sie liefert*, und `code`.\n",
			page.assemble(List.of("Füge eine <s i=\"0\">Regel</s> hinzu, <s i=\"0\">die sie liefert</s>, und <x i=\"1\"/>."),
				List.of(), MarkdownTranslation.KEEP_ANCHORS, problems));
		assertEquals(List.of(), problems);

		assertEquals(content, page.assemble(List.of("<x i=\"1\"/> <s i=\"0\">Regel</s> <x i=\"1\"/>."),
			List.of(), MarkdownTranslation.KEEP_ANCHORS, problems));
		assertEquals(1, problems.size());
	}

	/**
	 * Tests a page without front matter gets one for the added lines.
	 */
	@Test
	public void testCreatedFrontMatter() {
		MarkdownTranslation page = new MarkdownTranslation("# Title\n", Collections.emptySet());
		String result = page.assemble(Collections.emptyList(), List.of("key: value"), MarkdownTranslation.KEEP_ANCHORS,
			new ArrayList<>());
		assertEquals("---\nkey: value\n---\n\n# Title\n", result);
		assertEquals("value", MarkdownTranslation.getFrontMatterValue(result, "key"));
	}

	/**
	 * Tests the decision whether a target page is written.
	 */
	@Test
	public void testState() {
		assertEquals(PageState.MISSING, HelpTranslation.state("abc", null));
		assertEquals(PageState.MAINTAINED, HelpTranslation.state("abc", "---\ndescription: x\n---\n# T\n"));
		assertEquals(PageState.MAINTAINED, HelpTranslation.state("abc", "# T\n"));
		assertEquals(PageState.CURRENT,
			HelpTranslation.state("abc", "---\ndescription: x\ntranslated-from: abc\n---\n# T\n"));
		assertEquals(PageState.OUTDATED,
			HelpTranslation.state("abc", "---\ndescription: x\ntranslated-from: def\n---\n# T\n"));
	}

	/**
	 * Tests translating a help folder: missing, outdated, current and maintained pages, images and
	 * section anchors of links.
	 */
	@Test
	public void testHelpFolder() throws IOException {
		File root = _tmp.getRoot();
		write(root, "en/index.md", "---\ndescription: The help.\n---\n\n# Help\n\nSee [details](doc:chapter/page#first-section).\n");
		write(root, "en/chapter/page.md",
			"---\ndescription: A page.\n---\n\n# Page\n\n## First section\n\nText, see [above](#first-section).\n");
		write(root, "en/chapter/manual.md", "---\ndescription: Manual.\n---\n\n# Manual\n");
		write(root, "en/chapter/shot.png", "PNG");
		write(root, "de/chapter/manual.md", "---\ndescription: Handbuch.\n---\n\n# Handbuch\n");

		HelpTranslation help = new HelpTranslation(root, EN, new SystemStreamLog());
		assertEquals(List.of(DE), help.getTargetLanguages());
		assertEquals(Map.of("index.md", PageState.MISSING, "chapter/page.md", PageState.MISSING,
			"chapter/manual.md", PageState.MAINTAINED), help.states(DE));

		List<String> pages = help.pagesToTranslate(DE);
		assertEquals(List.of("chapter/page.md", "index.md"), pages);
		help.translate(FAKE, DE, pages);

		String digest = FileDigest.sha256Hex(new File(root, "en/chapter/page.md"));
		assertEquals("---\ndescription: AZ PAGEZ.\ntranslated-from: " + digest + "\n---\n\n# PAGEZ\n\n"
			+ "## FIRSTZ SECTIONZ\n\nTEXTZ, SEEZ [ABOVEZ](#firstz-sectionz).\n", read(root, "de/chapter/page.md"));
		assertTrue(read(root, "de/index.md").contains("[DETAILSZ](doc:chapter/page#firstz-sectionz)"));
		assertEquals("---\ndescription: Handbuch.\n---\n\n# Handbuch\n", read(root, "de/chapter/manual.md"));
		assertFalse(new File(root, "de/chapter/shot.png").exists());

		// Everything is up to date.
		help = new HelpTranslation(root, EN, new SystemStreamLog());
		assertEquals(List.of(), help.pagesToTranslate(DE));

		// A changed page is translated again, together with the page linking to its sections.
		write(root, "en/chapter/page.md",
			"---\ndescription: A page.\n---\n\n# Page\n\n## Second section\n\nText.\n");
		help = new HelpTranslation(root, EN, new SystemStreamLog());
		assertEquals(PageState.OUTDATED, help.states(DE).get("chapter/page.md"));
		assertEquals(PageState.CURRENT, help.states(DE).get("index.md"));
		assertEquals(List.of("chapter/page.md", "index.md"), help.pagesToTranslate(DE));
	}

	/**
	 * Tests that the marker of the source page is not copied into the translation.
	 */
	@Test
	public void testIgnoredKey() {
		String content = "---\ntranslated-from: old\norder: 1\n---\n\nText.\n";
		MarkdownTranslation page = new MarkdownTranslation(content, Set.of(HelpTranslation.TRANSLATED_FROM_KEY));
		assertEquals("---\norder: 1\ntranslated-from: new\n---\n\nText.\n",
			page.assemble(Collections.emptyList(), List.of("translated-from: new"), MarkdownTranslation.KEEP_ANCHORS,
				new ArrayList<>()));
	}

	private static void write(File root, String path, String content) throws IOException {
		File file = new File(root, path);
		file.getParentFile().mkdirs();
		Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
	}

	private static String read(File root, String path) throws IOException {
		return Files.readString(new File(root, path).toPath(), StandardCharsets.UTF_8);
	}

}
