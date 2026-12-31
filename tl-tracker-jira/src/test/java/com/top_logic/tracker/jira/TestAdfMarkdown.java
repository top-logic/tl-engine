/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Test of {@link AdfMarkdown}: Markdown survives the way through the Atlassian Document
 * Format of Jira Cloud, the ADF nodes of the subset are written as their Markdown, and every other
 * node degrades to its text without failing.
 */
public class TestAdfMarkdown extends TestCase {

	private static final ObjectMapper JSON = new ObjectMapper();

	/**
	 * The supported subset of Markdown reads back as written.
	 */
	public void testRoundTrip() {
		for (String markdown : List.of(
			"Users log in.",
			"Users log in.\nWith a password.",
			"# Title\n\nText with *emphasis*, **strong**, `code` and a [link](https://example.com/a?b=c).",
			"## Steps\n\n1. First\n2. Second\n\n- one\n- two",
			"3. Third\n4. Fourth",
			"- outer\n  - inner\n- next",
			"```java\nint x = 1;\n\nint y = 2;\n```",
			"> Quoted\n> text",
			"Before\n\n---\n\nAfter",
			"snake_case and file_name.txt stay as they are",
			"Done in commit 4711abc, merged with #12.",
			"Literal \\*stars\\* and \\[brackets\\]",
			"#12 is not a heading")) {
			assertEquals(markdown, AdfMarkdown.toMarkdown(roundTrip(AdfMarkdown.toAdf(markdown))));
		}
	}

	/**
	 * The ADF of a paragraph with marks and a line break, as Jira Cloud takes it.
	 */
	public void testAdf() throws Exception {
		Map<String, Object> adf = AdfMarkdown.toAdf("A **b** [c](https://x.example/)\nd");
		assertEquals(JSON.readTree("""
			{"type":"doc","version":1,"content":[{"type":"paragraph","content":[
			  {"type":"text","text":"A "},
			  {"type":"text","text":"b","marks":[{"type":"strong"}]},
			  {"type":"text","text":" "},
			  {"type":"text","text":"c","marks":[{"type":"link","attrs":{"href":"https://x.example/"}}]},
			  {"type":"hardBreak"},
			  {"type":"text","text":"d"}]}]}
			"""), JSON.valueToTree(adf));
		assertEquals(JSON.readTree("{\"type\":\"doc\",\"version\":1,\"content\":[]}"),
			JSON.valueToTree(AdfMarkdown.toAdf("")));
	}

	/**
	 * Jira refuses a heading, a quote or a thematic break in a list or a quote, an item of a list
	 * starting with a list, and code with another mark than a link.
	 */
	public void testNesting() throws Exception {
		assertEquals(JSON.readTree("""
			{"type":"doc","version":1,"content":[
			  {"type":"blockquote","content":[
			    {"type":"paragraph","content":[{"type":"text","text":"Title","marks":[{"type":"strong"}]}]},
			    {"type":"paragraph","content":[{"type":"text","text":"inner"}]}]},
			  {"type":"bulletList","content":[
			    {"type":"listItem","content":[
			      {"type":"paragraph","content":[]},
			      {"type":"bulletList","content":[
			        {"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"deep"}]}]}]}]}]},
			  {"type":"blockquote","content":[{"type":"paragraph","content":[]}]},
			  {"type":"paragraph","content":[
			    {"type":"text","text":"a","marks":[{"type":"code"}]},
			    {"type":"text","text":"b","marks":[{"type":"link","attrs":{"href":"https://x.example/"}},{"type":"code"}]}]}]}
			"""), JSON.valueToTree(AdfMarkdown.toAdf(
			"> # Title\n> ***\n> > inner\n\n- - deep\n\n>\n\n**`a`**[`b`](https://x.example/)")));
	}

	/**
	 * Nodes outside the subset degrade to their text; a node without text is left out; nothing
	 * fails.
	 */
	public void testUnknownNodes() throws Exception {
		Object adf = JSON.readValue("""
			{"type":"doc","version":1,"content":[
			  {"type":"panel","attrs":{"panelType":"info"},"content":[
			    {"type":"paragraph","content":[{"type":"text","text":"In a panel"}]}]},
			  {"type":"paragraph","content":[
			    {"type":"mention","attrs":{"id":"5b10","text":"@Mia Krystof"}},
			    {"type":"text","text":" sees "},
			    {"type":"emoji","attrs":{"shortName":":smile:"}},
			    {"type":"text","text":" "},
			    {"type":"inlineCard","attrs":{"url":"https://example.com/x"}},
			    {"type":"text","text":" "},
			    {"type":"status","attrs":{"text":"DONE","color":"green"}},
			    {"type":"text","text":"struck","marks":[{"type":"strike"}]},
			    {"type":"text","text":"colored","marks":[{"type":"textColor","attrs":{"color":"#ff0000"}}]}]},
			  {"type":"mediaSingle","content":[{"type":"media","attrs":{"id":"abc","type":"file"}}]},
			  {"type":"table","content":[
			    {"type":"tableRow","content":[
			      {"type":"tableHeader","content":[{"type":"paragraph","content":[{"type":"text","text":"Head"}]}]}]}]},
			  {"type":"somethingNew","content":"not a list"},
			  "not a node",
			  {"content":[{"type":"text","text":"no type"}]}
			]}
			""", Object.class);
		assertEquals("In a panel\n\n@Mia Krystof sees :smile: https://example.com/x DONE~~struck~~colored\n\nHead\n\nno type",
			AdfMarkdown.toMarkdown(adf));

		assertEquals("", AdfMarkdown.toMarkdown(null));
		assertEquals("A text as it is", AdfMarkdown.toMarkdown("A text as it is"));
		assertEquals("", AdfMarkdown.toMarkdown(Map.of("type", "doc")));
		assertEquals("", AdfMarkdown.toMarkdown(List.of(1, 2)));
	}

	/**
	 * The description of the example issue of the description of the Jira Cloud platform REST API.
	 */
	public void testPublishedExample() throws Exception {
		Object description = JSON.readValue(
			"{\"type\":\"doc\",\"version\":1,\"content\":[{\"type\":\"paragraph\",\"content\":"
				+ "[{\"type\":\"text\",\"text\":\"Main order flow broken\"}]}]}",
			Object.class);
		assertEquals("Main order flow broken", AdfMarkdown.toMarkdown(description));
	}

	private static Object roundTrip(Map<String, Object> adf) {
		try {
			return JSON.readValue(JSON.writeValueAsString(adf), Object.class);
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

}
