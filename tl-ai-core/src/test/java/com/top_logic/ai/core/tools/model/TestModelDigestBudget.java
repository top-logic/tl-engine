/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.model.ModelService;

/**
 * The model digest fits the character budget of a tool result by shortening its largest modules to
 * their type names, with the modules of the test model {@code test.digest.*}.
 */
public class TestModelDigestBudget extends BasicTestCase {

	private static final String BIG = "test.digest.big";

	private static final String SMALL1 = "test.digest.small1";

	private static final String SMALL2 = "test.digest.small2";

	private static final String UNKNOWN = "test.digest.nothere";

	private static final List<String> ALL = List.of(BIG, SMALL1, SMALL2);

	private static final String SHORTENED = "## Shortened modules";

	private static final String NOT_FOUND = "## Modules not found";

	private static final String BIG_NAMES = "\n## " + BIG + " (7 types, 1 enum) - type names only\n"
		+ "enum Kind\n"
		+ "class Account, Contract, Invoice, Order, Product, Secret, Supplier\n";

	private static final String SMALL1_FULL = "\n## " + SMALL1 + " (1 type)\n"
		+ "\n"
		+ "class Note extends tl.model:TLObject {\n"
		+ "  text: tl.core:String\n"
		+ "}\n";

	private static final String SMALL2_FULL = "\n## " + SMALL2 + " (1 type)\n"
		+ "\n"
		+ "class Tag extends tl.model:TLObject {\n"
		+ "  name: tl.core:String (mandatory)\n"
		+ "}\n";

	private static final String PREAMBLE = "# Application Model\n"
		+ "// Notation: `name: Type` property · `name: -> Type` reference · `Type[]` collection · `(...)` modifiers: mandatory, derived, composite, override · `// text` description\n"
		+ "// Type names: unqualified within the same module, else fully qualified. interface = abstract (no direct instances), class = instantiable.\n";

	private static final Instant T0 = Instant.parse("2026-12-10T10:00:00Z");

	private static final TokenUsage USAGE = new TokenUsage(10, 5, 0, 0, 0);

	/**
	 * Without a budget, the digest is the complete one, in the notation it always had.
	 */
	public void testWithoutBudgetTheDigestIsComplete() {
		String digest = digest(List.of(SMALL1, SMALL2), ToolExecutionContext.UNLIMITED_RESULT_CHARS,
			ModelSecurity.UNCHECKED);

		assertEquals(PREAMBLE + SMALL1_FULL + SMALL2_FULL, digest);
	}

	/**
	 * A digest that fits its budget is the complete one.
	 */
	public void testFittingDigestIsComplete() {
		String full = digest(ALL, ToolExecutionContext.UNLIMITED_RESULT_CHARS, ModelSecurity.UNCHECKED);

		assertEquals(full, digest(ALL, full.length(), ModelSecurity.UNCHECKED));
		assertFalse(full, full.contains(SHORTENED));
	}

	/**
	 * With a tight budget, the large module is the one with type names only, the small ones stay
	 * complete, and the closing section names the large one and the call that delivers it.
	 */
	public void testTightBudgetShortensTheLargestModule() {
		String full = digest(ALL, ToolExecutionContext.UNLIMITED_RESULT_CHARS, ModelSecurity.UNCHECKED);
		int budget = full.length() - 1;

		String digest = digest(ALL, budget, ModelSecurity.UNCHECKED);

		assertTrue("Within the budget: " + digest.length() + " > " + budget, digest.length() <= budget);
		assertContains(BIG_NAMES, digest);
		assertFalse("No part of the large module: " + digest, digest.contains("variant: tl.core:String"));
		assertContains(SMALL1_FULL, digest);
		assertContains(SMALL2_FULL, digest);

		int section = digest.indexOf(SHORTENED);
		assertTrue("No closing section: " + digest, section >= 0);
		String hint = digest.substring(section);
		assertContains(ModelBrowserTool.OUTLINE_MODEL, hint);
		assertContains(ModelBrowserTool.MODULES + "=[\"" + BIG + "\"]", hint);
		assertTrue(hint, hint.endsWith("\n" + BIG + "\n"));
	}

	/**
	 * A budget no shortening can meet keeps every module with its type names, and the loop cuts it.
	 */
	public void testBudgetTooSmallForAllNamesKeepsAllNames() {
		String digest = digest(ALL, 10, ModelSecurity.UNCHECKED);

		assertContains(BIG_NAMES, digest);
		assertContains("\n## " + SMALL1 + " (1 type) - type names only\nclass Note\n", digest);
		assertContains("\n## " + SMALL2 + " (1 type) - type names only\nclass Tag\n", digest);
		assertTrue(digest, digest.endsWith("\n" + BIG + ", " + SMALL1 + ", " + SMALL2 + "\n"));
	}

	/**
	 * Asked for the large module alone, the digest delivers its parts within the same budget.
	 */
	public void testModulesDeliversTheShortenedModule() {
		String full = digest(ALL, ToolExecutionContext.UNLIMITED_RESULT_CHARS, ModelSecurity.UNCHECKED);

		String digest = digest(List.of(BIG), full.length() - 1, ModelSecurity.UNCHECKED);

		assertContains("class Account extends tl.model:TLObject {\n", digest);
		assertContains("  variant: tl.core:String\n", digest);
		assertContains("enum Kind { A, B }\n", digest);
		assertFalse(digest, digest.contains(SHORTENED));
		assertFalse("Only the requested module: " + digest, digest.contains(SMALL1));
	}

	/**
	 * A type the principal may not read appears in neither form of its module.
	 */
	public void testUnreadableTypeIsNotNamedInTheShortenedForm() {
		ModelSecurity withoutSecret = without(BIG + ":Secret");
		String full = digest(ALL, ToolExecutionContext.UNLIMITED_RESULT_CHARS, withoutSecret);
		assertFalse(full, full.contains("Secret"));

		String digest = digest(ALL, full.length() - 1, withoutSecret);

		assertContains(SHORTENED, digest);
		assertContains("\n## " + BIG + " (6 types, 1 enum) - type names only\n", digest);
		assertFalse(digest, digest.contains("Secret"));
	}

	/**
	 * A requested name that names no module is reported, and a module the principal may not read is
	 * reported the same way.
	 */
	public void testUnknownAndUnreadableModulesAreReportedAlike() {
		String digest = digest(List.of(SMALL1, SMALL2, UNKNOWN), ToolExecutionContext.UNLIMITED_RESULT_CHARS,
			without(SMALL2 + ":Tag"));

		assertContains(SMALL1_FULL, digest);
		assertFalse(digest, digest.contains("class Tag"));
		assertTrue(digest, digest.endsWith(NOT_FOUND
			+ "\n// No module you may read has one of these names: " + SMALL2 + ", " + UNKNOWN + "\n"));
	}

	/**
	 * Only names that select nothing: the answer is the report alone, and the tool names them too.
	 */
	public void testOnlyUnknownModules() {
		String digest = digest(List.of(UNKNOWN), ToolExecutionContext.UNLIMITED_RESULT_CHARS,
			ModelSecurity.UNCHECKED);

		assertEquals("\n" + NOT_FOUND + "\n// No module you may read has one of these names: " + UNKNOWN + "\n",
			digest);
		assertContains(UNKNOWN,
			new ModelBrowserTool().outlineModel(null, List.of(UNKNOWN), ToolContext.unrestricted()));
	}

	/**
	 * A requested framework module is described although framework modules are not included.
	 */
	public void testRequestedFrameworkModuleIsIncluded() {
		String digest = ModelDigestGenerator.generate(model(), false, List.of("tl.ai.execution"),
			ToolExecutionContext.UNLIMITED_RESULT_CHARS, ModelSecurity.UNCHECKED, Locale.ENGLISH);

		assertContains("\n## tl.ai.execution (", digest);
		assertFalse(digest, digest.contains(NOT_FOUND));
	}

	/**
	 * In an agent run whose loop truncates at less than the complete digest, the tool shortens the
	 * digest itself - including the envelope the framework puts around it - and the loop leaves the
	 * result as it is.
	 */
	public void testInAgentRunTheLoopDoesNotTruncate() {
		String full = digest(ALL, ToolExecutionContext.UNLIMITED_RESULT_CHARS, ModelSecurity.UNCHECKED);
		int limit = full.length();

		ToolCatalog tools = new ToolCatalog();
		AnnotatedTools.from(new ModelBrowserTool()).stream()
			.filter(tool -> tool.name().equals(ModelBrowserTool.OUTLINE_MODEL))
			.forEach(tools::register);
		tools.freeze();

		String args = "{\"" + ModelBrowserTool.MODULES + "\": [\"" + BIG + "\", \"" + SMALL1 + "\", \""
			+ SMALL2 + "\"]}";
		AgentParams params = new AgentParams("test-model", "system", 10, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
		AgentLoop loop = new AgentLoop(params,
			new ScriptedModel(Script.of(
				Reply.of(List.of(new ToolCall("c1", ModelBrowserTool.OUTLINE_MODEL, args))).withUsage(USAGE),
				Reply.of(List.of(new TextContent("Done."))).withUsage(USAGE))),
			tools, limit);

		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", T0, List.of(new TextContent("Outline the model."))));
		List<AgentEvent> events = new ArrayList<>();
		loop.run(conversation, ToolContext.unrestricted(), events::add);

		String result = toolResult(conversation);
		assertTrue("Within the limit: " + result.length() + " > " + limit, result.length() <= limit);
		assertContains(SHORTENED, result);
		assertContains(BIG_NAMES, result);
		assertFalse("The loop cut nothing: " + events,
			events.stream().anyMatch(AgentEvent.ToolCallResultTruncated.class::isInstance));
	}

	private static String toolResult(Conversation conversation) {
		ToolResultMessage message = conversation.messages().stream()
			.filter(ToolResultMessage.class::isInstance)
			.map(ToolResultMessage.class::cast)
			.findFirst()
			.orElseThrow(() -> new AssertionError("No tool result recorded."));
		assertTrue("Tool result completed: " + message.state(), message.state() instanceof ToolState.Completed);
		return ((ToolState.Completed) message.state()).result();
	}

	private static String digest(Collection<String> modules, int budget, ModelSecurity security) {
		return ModelDigestGenerator.generate(model(), false, modules, budget, security, Locale.ENGLISH);
	}

	private static TLModel model() {
		return ModelService.getApplicationModel();
	}

	/** A principal that may read every type except the given one. */
	private static ModelSecurity without(String qualifiedTypeName) {
		TLClass excluded = (TLClass) TLModelUtil.findType(qualifiedTypeName);
		Set<TLClass> accessible = new HashSet<>();
		model().getModules().forEach(module -> module.getClasses().forEach(accessible::add));
		accessible.remove(excluded);
		return new ModelSecurity() {
			@Override
			public boolean canDiscover(TLObject obj) {
				return true;
			}

			@Override
			public boolean canRead(TLObject obj) {
				return true;
			}

			@Override
			public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
				return true;
			}

			@Override
			public boolean canWrite(TLObject obj) {
				return false;
			}

			@Override
			public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
				return false;
			}

			@Override
			public boolean canDelete(TLObject obj) {
				return false;
			}

			@Override
			public boolean canCreate(TLClass type, TLObject context) {
				return false;
			}

			@Override
			public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
				return false;
			}

			@Override
			public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
				return false;
			}

			@Override
			public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
				return false;
			}

			@Override
			public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
				return List.copyOf(objects);
			}

			@Override
			public Set<TLClass> accessibleTypes(BoundCommandGroup operation) {
				return accessible;
			}
		};
	}

	/**
	 * The test model with the modules {@code test.digest.*}, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestModelDigestBudget.class), ModelService.Module.INSTANCE));
	}
}
