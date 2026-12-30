/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Keeps the TL-Script a model is taught with honest: every example in {@link QueryLanguage}, in the
 * skills and in the agent prompts that the AI modules ship compiles.
 *
 * <p>
 * The examples are found by how they are written, so one that is added later is checked, too:
 * </p>
 * <ul>
 * <li>A block with three backquotes and the language <code>tlscript</code> holds a complete script.</li>
 * <li>Text between two double backquotes, the Markdown for code that contains backquotes, is an
 * expression. It may use variables it does not define.</li>
 * <li>An expression after the word "not" is a mistake the text warns of. It must not compile.</li>
 * </ul>
 *
 * <p>
 * Script written in any other way is reported, because nothing would check it. The examples use the
 * types of <code>test.scriptexamples.model.xml</code>.
 * </p>
 */
public class TestScriptExamples extends BasicTestCase {

	/** The directories of the AI modules next to the one of this module. */
	private static final Pattern AI_MODULE = Pattern.compile("tl-ai-.*|tl-chat.*");

	private static final String WEB_INF = "src/main/webapp/WEB-INF";

	/** The folders of {@link #WEB_INF} with the configurations that define skills and agents. */
	private static final List<String> CONFIG_FOLDERS = List.of("conf", "autoconf");

	/** The language of a block that holds a script. */
	private static final String SCRIPT_BLOCK = "tlscript";

	/** A block with its language and content, or an expression with an optional "not" before it. */
	private static final Pattern CODE = Pattern.compile(
		"```(?<language>\\w*)[^\\n]*\\n(?<block>.*?)\\n[ \\t]*```"
			+ "|(?<not>\\bnot\\s+)?(?<!`)``(?!`)(?<span>.+?)(?<!`)``(?!`)",
		Pattern.DOTALL);

	/** The name of a variable, or a JSON property, which is no script. */
	private static final Pattern VARIABLE_NAME = Pattern.compile("`\\$\\w+`|\\\\?\"\\$\\w+\\\\?\"");

	/** What only occurs in a script: the use of a variable, or a call with a model element. */
	private static final Pattern SCRIPT = Pattern.compile("\\$[A-Za-z_]\\w*|\\w\\(`[^`\\s]+:[^`\\s]+`");

	/** Code in the text that calls a function, by its name alone or on a value. */
	private static final Pattern CODE_WITH_CALL = Pattern.compile("(?<!`)`(?<code>[^`\\n]*\\w\\([^`\\n]*)`(?!`)");

	private static final Pattern CALL = Pattern.compile("(?<![\\w-])(?<name>[a-zA-Z_]\\w*)\\(");

	private static final Pattern VARIABLE = Pattern.compile("\\$([A-Za-z_]\\w*)");

	/** Code between single backquotes that calls a function on a text, a list or a result. */
	private static final Pattern CODE_WITH_CHAINED_CALL = Pattern.compile("`[^`\n]*[\"')\\]]\\.\\w+\\([^`\n]*`");

	/** What a text writes where something is filled in. */
	private static final Pattern PLACEHOLDER = Pattern.compile("<<[A-Z_]+>>");

	/** The placeholders in the system prompt of an agent that its catalogs replace. */
	private static final Set<String> CATALOGS =
		Set.of(AgentFactory.TOOLS_PLACEHOLDER, AgentFactory.DELEGATES_PLACEHOLDER, "<<AVAILABLE_SKILLS>>");

	/** The agents whose prompts quote the messages of users, with code of any language in them. */
	private static final Set<String> QUOTING_AGENTS = Set.of("agent TL_PromptImprover", "agent TL_ChatTitler");

	/** A text a model reads, with the place it comes from. */
	private record Prompt(String name, String source, String text) {
		// Pure value.
	}

	/** An example of a text; one that is not valid shows a mistake. */
	private record Example(String script, boolean complete, boolean valid) {
		// Pure value.
	}

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	/** Every example of the shared texts compiles, and every mistake they show does not. */
	public void testTheSharedTexts() {
		assertNoProblems(List.of(prompt("QueryLanguage.CHEAT_SHEET", QueryLanguage.CHEAT_SHEET)), Set.of());
		assertContains(QueryLanguage.RULES, QueryLanguage.READING);
		assertContains(QueryLanguage.READING, QueryLanguage.CHEAT_SHEET);
	}

	/** Every line of the shared texts that states a fact has an example. */
	public void testEveryFactHasAnExample() {
		for (String line : QueryLanguage.CHEAT_SHEET.split("\n")) {
			if (line.startsWith("- ")) {
				assertFalse("No example in: " + line, examples(line).isEmpty());
			}
		}
	}

	/** Every example of the skills and agents of all AI modules compiles. */
	public void testTheShippedSkillsAndAgents() throws Exception {
		Map<String, Prompt> prompts = shippedPrompts();

		assertTrue("Found: " + prompts.keySet(), prompts.keySet().containsAll(
			List.of("skill tl-change-data", "skill tl-query-data", "agent TL_SingleAgent", "agent TL_ScriptWriter",
				"skill tl-build-views", "skill tl-web-browser")));
		assertNoProblems(prompts.values(), toolNames());
	}

	/** The check reports an unknown function, a wrong model name and a placeholder nothing fills. */
	public void testMistakesAreFound() {
		assertProblem("``[1, 2].fold(0, a -> b -> $a + $b)``");
		assertProblem("``$x.get(`m:Item.price`)``");
		assertProblem("``$x.get(`m.Item#price`)``");
		assertProblem("```tlscript\n$x.size()\n```");
		assertProblem("```\n$x.size()\n```");
		assertProblem("not ``[1].size()``");
		assertProblem("<<QUERY_LANGUAGE_CHEATSHEET>>");
		assertProblem("e.g. all(`m:Item`).size()");
		assertProblem("e.g. $x.size()");
		assertProblem("e.g. `[1, 2].size()`");
		assertProblem("``[1].size()``, folded with `.fold(...)`");
		assertProblem("``[1].size()``, folded with `fold(list, value)`");
	}

	/** What the shared texts state about results. */
	public void testStatedResults() {
		assertNull(run("{ map = {\"A\": 10}; $map[\"B\"] }"));
		assertEquals(10.0, run("{ map = {\"A\": 10}; $map[\"A\"] }"));
		assertEquals(10.0, run("{ list = [10, 20]; $list[0] }"));
		assertNull(run("{ list = [10, 20]; $list[2] }"));
		assertNull(run("[].singleElement()"));
		assertFails("[1, 2].singleElement()");
		assertEquals(Boolean.FALSE, run("\"a\" == \"A\""));
		assertEquals(Boolean.TRUE, run("\"a\".isStringEqual(\"A\")"));
		assertEquals(Boolean.TRUE, run("\"abc\".stringContains(\"B\")"));
		assertNull(run("switch (3) { 1: \"one\"; 2: \"two\"; }"));
		assertNull(run("switch { 1 > 2: \"a\"; }"));
		assertEquals("medium", run("{ n = 50; $n > 100 ? \"big\" : $n > 10 ? \"medium\" : \"small\" }"));
		assertEquals(6.0, run("[1, 2, 3].reduce(0, sum -> x -> $sum + $x)"));
		assertEquals(3.0, run("{ add = a -> b -> $a + $b; $add(1, 2) }"));
	}

	/** An object is not among the instances of its type before it is committed. */
	public void testAllMissesTheObjectsOfItsTransaction() {
		assertEquals(run("all(`m:Item`).size()"), run("{ new(`m:Item`); all(`m:Item`).size() }"));
	}

	private static Object run(String script) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			// Never committed.
			return TLScriptExecutor.run(TLScriptExecutor.compile(script));
		}
	}

	private static void assertFails(String script) {
		try {
			run(script);
		} catch (RuntimeException ex) {
			return;
		}
		fail("Must fail: " + script);
	}

	private static Prompt prompt(String name, String text) {
		return new Prompt(name, name, text);
	}

	private static void assertNoProblems(Collection<Prompt> prompts, Set<String> tools) {
		List<String> problems = new ArrayList<>();
		for (Prompt prompt : prompts) {
			problems.addAll(problems(prompt, tools));
		}
		assertTrue(String.join("\n", problems), problems.isEmpty());
	}

	private static void assertProblem(String text) {
		assertFalse("Not found: " + text, problems(prompt("test", text), Set.of()).isEmpty());
	}

	/**
	 * Everything that is wrong with the scripts of a text.
	 *
	 * @param tools
	 *        The names of the tools, which a text calls beside the functions.
	 */
	private static List<String> problems(Prompt prompt, Set<String> tools) {
		List<String> result = new ArrayList<>();
		String text = QueryLanguage.expand(prompt.text());
		Matcher placeholder = PLACEHOLDER.matcher(text);
		while (placeholder.find()) {
			boolean filled = prompt.name().startsWith("agent ") && CATALOGS.contains(placeholder.group());
			if (!filled) {
				result.add(prompt.source() + ": a placeholder that nothing fills: " + placeholder.group());
			}
		}

		List<Example> examples = examples(text);
		for (Example example : examples) {
			String error = compileError(example);
			if (example.valid() && error != null) {
				result.add(prompt.source() + ": " + example.script() + "\n  " + error);
			}
			if (!example.valid() && error == null) {
				result.add(prompt.source() + ": shown as a mistake, but compiles: " + example.script());
			}
		}

		String prose = CODE.matcher(text).replaceAll(match -> {
			boolean unmarkedBlock = match.group().startsWith("```\n");
			return unmarkedBlock ? Matcher.quoteReplacement(match.group()) : " ";
		});
		Matcher script = SCRIPT.matcher(VARIABLE_NAME.matcher(prose).replaceAll(" "));
		while (!QUOTING_AGENTS.contains(prompt.name()) && script.find()) {
			result.add(prompt.source() + ": a script that is not marked as one, at: " + script.group());
		}

		Matcher chained = CODE_WITH_CHAINED_CALL.matcher(prose);
		while (!QUOTING_AGENTS.contains(prompt.name()) && chained.find()) {
			result.add(prompt.source() + ": a script that is not marked as one: " + chained.group());
		}

		if (!examples.isEmpty()) {
			Set<String> functions = Set.copyOf(SearchBuilder.getInstance().getMethodNames());
			Matcher code = CODE_WITH_CALL.matcher(prose);
			while (code.find()) {
				Matcher call = CALL.matcher(code.group("code"));
				while (call.find()) {
					String name = call.group("name");
					if (!functions.contains(name) && !tools.contains(name)) {
						result.add(prompt.source() + ": no such function: " + code.group());
					}
				}
			}
		}
		return result;
	}

	private static List<Example> examples(String text) {
		List<Example> result = new ArrayList<>();
		Matcher code = CODE.matcher(text);
		while (code.find()) {
			String span = code.group("span");
			if (span != null) {
				result.add(new Example(span.strip(), false, code.group("not") == null));
			} else if (SCRIPT_BLOCK.equals(code.group("language"))) {
				result.add(new Example(code.group("block"), true, true));
			}
		}
		return result;
	}

	/** Why an example does not compile, <code>null</code> if it does. */
	private static String compileError(Example example) {
		StringBuilder source = new StringBuilder();
		if (!example.complete()) {
			Set<String> variables = new LinkedHashSet<>();
			Matcher variable = VARIABLE.matcher(example.script());
			while (variable.find()) {
				variables.add(variable.group(1));
			}
			for (String name : variables) {
				source.append(name).append(" -> ");
			}
		}
		source.append(example.script());
		try {
			TLScriptExecutor.compile(source.toString());
			return null;
		} catch (RuntimeException ex) {
			return TLScriptExecutor.messageOf(ex);
		}
	}

	/** The contents of all skills and the system prompts of all agents of the AI modules. */
	private static Map<String, Prompt> shippedPrompts() throws Exception {
		DocumentBuilder parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
		Map<String, Prompt> result = new LinkedHashMap<>();
		for (Path file : configurations()) {
			Document config = parser.parse(file.toFile());
			collect(result, file, config, "skill", "content");
			collect(result, file, config, "agent", "system-prompt");
		}
		return result;
	}

	/** The names of all tools the skills and agents of the AI modules use, as a model calls them. */
	private static Set<String> toolNames() throws Exception {
		DocumentBuilder parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
		Set<String> result = new HashSet<>();
		for (Path file : configurations()) {
			NodeList tools = parser.parse(file.toFile()).getElementsByTagName("tool");
			for (int n = 0; n < tools.getLength(); n++) {
				String name = ((Element) tools.item(n)).getAttribute("name");
				result.add(name.substring(name.lastIndexOf('.') + 1));
			}
		}
		return result;
	}

	private static void collect(Map<String, Prompt> result, Path file, Document config, String tag, String textTag) {
		NodeList definitions = config.getElementsByTagName(tag);
		for (int n = 0; n < definitions.getLength(); n++) {
			Element definition = (Element) definitions.item(n);
			for (Node child = definition.getFirstChild(); child != null; child = child.getNextSibling()) {
				if (textTag.equals(child.getNodeName())) {
					String name = tag + " " + definition.getAttribute("name");
					Prompt clash = result.put(name, new Prompt(name, name + " in " + file, child.getTextContent()));
					assertNull("Defined twice: " + name, clash);
				}
			}
		}
	}

	/** The XML configurations of all AI modules of the reactor. */
	private static List<Path> configurations() throws IOException {
		List<Path> result = new ArrayList<>();
		try (Stream<Path> siblings = Files.list(Path.of("").toAbsolutePath().getParent())) {
			for (Path module : siblings.sorted().toList()) {
				if (!AI_MODULE.matcher(module.getFileName().toString()).matches()) {
					continue;
				}
				for (String folder : CONFIG_FOLDERS) {
					Path configs = module.resolve(WEB_INF).resolve(folder);
					if (!Files.isDirectory(configs)) {
						continue;
					}
					try (Stream<Path> files = Files.walk(configs)) {
						files.filter(file -> file.toString().endsWith(".xml")).sorted().forEach(result::add);
					}
				}
			}
		}
		return result;
	}

	/** The model and the knowledge base the scripts compile against. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestScriptExamples.class), ModelService.Module.INSTANCE));
	}

}
