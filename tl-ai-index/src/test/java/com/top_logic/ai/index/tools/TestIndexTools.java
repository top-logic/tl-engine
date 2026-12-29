/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.tools;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.citation.ReadingList;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamHandler;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.util.model.ModelService;

/**
 * A model calls {@code search} and {@code similar} in a real agent run, and reads hits with their ids,
 * their brief agent representation, their passages and the page they are on - marked as business data.
 * The hits land on the reading list of the run; an object the run may not read and a call in a system
 * context do not.
 */
public class TestIndexTools extends BasicTestCase {

	/** A material with an agent representation. */
	private static final String DESCRIBED_MATERIAL = "test.aiindex:DescribedMaterial";

	private static final String CONFIG = """
		<index>
			<chunking page-marker="^\\[p\\.(\\d+)\\]$"/>
		</index>
		""";

	/** The tool answers of the last run, by call id. */
	private final Map<String, String> _answers = new HashMap<>();

	/** The reading list of the last run. */
	private ReadingList _readingList;

	/** A search and a similarity search: hits with id, passage, page; the start object left out. */
	public void testModelCallsBothTools() throws Exception {
		Person user = TestPerson.createPerson("tools-user");
		TLObject[] made = committed(() -> {
			TLObject project = create(PROJECT, Map.of("name", "Tools"));
			TLObject spec = create(DESCRIBED_MATERIAL, Map.of("name", "Pump specification", "project", project,
				"extractedText", "[p.1]\nIntroduction.\n[p.2]\nThe base plate is made of anodised aluminium."));
			TLObject twin = create(DESCRIBED_MATERIAL, Map.of("name", "Pump datasheet", "project", project,
				"extractedText", "[p.1]\nA base plate of anodised aluminium carries the pump."));
			return new TLObject[] { project, spec, twin };
		});
		Path dir = IndexFixture.tempDir("tl-ai-index-tools");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		try {
			ModelSecurity rights = new RunRights(new SearchFixture.Rights().read(List.of(made)));
			SearchFixture.asUser(user, () -> {
				run(index, rights,
					new ToolCall("c-search", "search", "{\"query\": \"anodised base plate\", \"types\": [\"test.searchindex:Material\"]}"),
					new ToolCall("c-similar", "similar", "{\"id\": \"" + ObjectIds.idOf(made[1]) + "\"}"));
				return null;
			});
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}

		String search = _answers.get("c-search");
		assertTrue(search, search.contains(tid(made[1])));
		assertTrue(search, search.contains("page 2"));
		assertTrue(search, search.contains("The base plate is made of anodised aluminium."));
		assertTrue("The answer is marked as business data: " + search, search.contains("<untrusted_"));
		assertTrue("A hit of a type with an agent-representation has its brief description: " + search,
			search.contains("Brief: Material: " + MetaLabelProvider.INSTANCE.getLabel(made[1])));

		String similar = _answers.get("c-similar");
		assertTrue(similar, similar.contains(tid(made[2])));
		assertTrue(similar, similar.contains("Brief: Material: " + MetaLabelProvider.INSTANCE.getLabel(made[2])));
		assertFalse("The start object is no hit: " + similar,
			similar.contains("1. {" + tid(made[1])));

		ReadSource shown = _readingList.find(ObjectIds.idOf(made[1]));
		assertNotNull("A hit of the search is on the reading list of the run.", shown);
		assertTrue(shown.text(), shown.text().contains("The base plate is made of anodised aluminium."));
		ReadSource near = _readingList.find(ObjectIds.idOf(made[2]));
		assertNotNull("A hit of the similarity search is on the reading list of the run.", near);
		assertTrue(near.text(), near.text().contains("A base plate of anodised aluminium carries the pump."));
	}

	/** An object the run may not read is no hit and does not land on the reading list. */
	public void testUnreadableObjectIsNeitherShownNorListed() throws Exception {
		Person user = TestPerson.createPerson("tools-reader");
		TLObject[] made = committed(() -> {
			TLObject project = create(PROJECT, Map.of("name", "Tools rights"));
			TLObject open = create(DESCRIBED_MATERIAL, Map.of("name", "Valve sheet", "project", project,
				"extractedText", "The upsilon valve opens at six bar."));
			TLObject closed = create(DESCRIBED_MATERIAL, Map.of("name", "Valve secret", "project", project,
				"extractedText", "The upsilon valve fails at nine bar."));
			return new TLObject[] { project, open, closed };
		});
		Path dir = IndexFixture.tempDir("tl-ai-index-tools");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		try {
			ModelSecurity rights = new RunRights(new SearchFixture.Rights().read(List.of(made[0], made[1])));
			SearchFixture.asUser(user, () -> {
				run(index, rights, new ToolCall("c-search", "search", "{\"query\": \"upsilon valve\"}"));
				return null;
			});
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}

		String search = _answers.get("c-search");
		assertTrue(search, search.contains(tid(made[1])));
		assertFalse(search, search.contains(tid(made[2])));
		assertFalse(search, search.contains("nine bar"));
		assertNotNull(_readingList.find(ObjectIds.idOf(made[1])));
		assertNull(_readingList.find(ObjectIds.idOf(made[2])));
	}

	/**
	 * The tools answer {@link IndexTools#DEFAULT_LIMIT} objects without a limit and at most
	 * {@link IndexTools#MAX_LIMIT} for a larger one, and tell that more objects match.
	 */
	public void testResultIsCapped() throws Exception {
		Person user = TestPerson.createPerson("tools-cap");
		List<TLObject> made = committed(() -> {
			List<TLObject> result = new ArrayList<>();
			TLObject project = create(PROJECT, Map.of("name", "Tools cap"));
			result.add(project);
			for (int i = 0; i < IndexTools.MAX_LIMIT + 5; i++) {
				result.add(create(STATEMENT, Map.of("text", "The phiquartz gauge number " + i + ".", "project", project)));
			}
			return result;
		});
		Path dir = IndexFixture.tempDir("tl-ai-index-tools");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		try {
			ModelSecurity rights = new RunRights(new SearchFixture.Rights().read(made));
			SearchFixture.asUser(user, () -> {
				run(index, rights,
					new ToolCall("c-default", "search", "{\"query\": \"phiquartz\", \"mode\": \"words\"}"),
					new ToolCall("c-large", "search",
						"{\"query\": \"phiquartz\", \"mode\": \"words\", \"limit\": 1000}"));
				return null;
			});
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}

		String byDefault = _answers.get("c-default");
		assertTrue(byDefault, byDefault.contains(IndexTools.DEFAULT_LIMIT + " objects, best first"));
		assertTrue(byDefault, byDefault.contains("More objects match"));
		String large = _answers.get("c-large");
		assertTrue(large, large.contains(IndexTools.MAX_LIMIT + " objects, best first"));
		assertTrue(large, large.contains("More objects match"));
	}

	/**
	 * An enumeration attribute filters the search without any configuration, by the name of the
	 * enumeration value; a reader who may not read the attribute gets no hit through the filter.
	 */
	public void testEnumerationFilterWithoutConfiguration() throws Exception {
		Person user = TestPerson.createPerson("tools-filter");
		TLObject[] made = committed(() -> {
			TLObject project = create(PROJECT, Map.of("name", "Tools filter"));
			TLObject risk = create(STATEMENT, Map.of("text", "The omikron seal may crack.", "kind", kind("RISK"),
				"project", project));
			TLObject requirement = create(STATEMENT, Map.of("text", "The omikron seal must hold.", "kind",
				kind("REQUIREMENT"), "project", project));
			return new TLObject[] { project, risk, requirement };
		});
		Path dir = IndexFixture.tempDir("tl-ai-index-tools");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		String filtered = "{\"query\": \"omikron seal\", \"filters\": [\"kind=RISK\"]}";
		try {
			SearchFixture.Rights all = new SearchFixture.Rights().read(List.of(made));
			SearchFixture.asUser(user, () -> {
				run(index, new RunRights(all), new ToolCall("c-filter", "search", filtered));
				return null;
			});
			String search = _answers.get("c-filter");
			assertTrue(search, search.contains(tid(made[1])));
			assertFalse(search, search.contains(tid(made[2])));

			SearchFixture.asUser(user, () -> {
				run(index, new RunRights(all.hide("kind")), new ToolCall("c-hidden", "search", filtered));
				return null;
			});
			String hidden = _answers.get("c-hidden");
			assertFalse(hidden, hidden.contains(tid(made[1])));
			assertFalse(hidden, hidden.contains(tid(made[2])));
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}
	}

	/**
	 * In a system context the engine allows every read, so the tools refuse the call with an error
	 * for the model - even for a run whose rights would allow everything - and list nothing.
	 */
	public void testCallInSystemContextIsRefused() throws Exception {
		TLObject[] made = committed(() -> {
			TLObject project = create(PROJECT, Map.of("name", "Tools system"));
			TLObject sheet = create(DESCRIBED_MATERIAL, Map.of("name", "Flange sheet", "project", project,
				"extractedText", "The phi flange is welded."));
			return new TLObject[] { project, sheet };
		});
		Path dir = IndexFixture.tempDir("tl-ai-index-tools");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		ToolContext context = new ToolContext(security(new RunRights(new SearchFixture.Rights().read(List.of(made)))),
			ApprovalCallback.AUTO_APPROVE);
		IndexTools tools = new IndexTools(() -> index);
		AtomicReference<String> search = new AtomicReference<>();
		AtomicReference<String> similar = new AtomicReference<>();
		try {
			Thread thread = new Thread(() -> ThreadContext.inSystemContext(TestIndexTools.class, () -> {
				try (ReadingListBinding.Binding binding = ReadingListBinding.bind(context.readingList())) {
					search.set(tools.search("phi flange", null, null, null, null, context));
					similar.set(tools.similar(ObjectIds.idOf(made[1]), null, null, null, context));
				}
			}));
			thread.start();
			thread.join(60_000);
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}

		assertNotNull(search.get());
		assertTrue(search.get(), search.get().startsWith("error: "));
		assertFalse(search.get(), search.get().contains("welded"));
		assertNotNull(similar.get());
		assertTrue(similar.get(), similar.get().startsWith("error: "));
		assertNull("A refused call lists nothing.", context.readingList().find(ObjectIds.idOf(made[1])));
	}

	/** How an answer names the given object: the identifier of its identity. */
	private static String tid(TLObject object) {
		return "\"" + ReadFilter.TID + "\":\"" + ObjectIds.idOf(object) + "\"";
	}

	private void run(SearchIndex index, ModelSecurity rights, ToolCall... calls) {
		ToolCatalog catalog = new ToolCatalog();
		for (Tool tool : AnnotatedTools.from(new IndexTools(() -> index))) {
			catalog.register(tool);
		}
		catalog.freeze();
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent("Wo steht etwas zur Grundplatte?"))));
		AgentLoop loop = new AgentLoop(new AgentParams("test-model", "You search for the user.", 6,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), new ScriptedModel(calls), catalog);
		ToolContext context = new ToolContext(security(rights), ApprovalCallback.AUTO_APPROVE);
		_readingList = context.readingList();
		_answers.clear();
		loop.run(conversation, context, event -> {
			// The tool results in the conversation are what matters.
		});
		for (Message message : conversation.messages()) {
			if (message instanceof ToolResultMessage result) {
				if (result.state() instanceof ToolState.Completed completed) {
					_answers.put(result.toolCallId(), completed.result());
				} else {
					fail("The call " + result.toolCallId() + " failed: " + result.state());
				}
			}
		}
		assertEquals(calls.length, _answers.size());
	}

	private static SecurityContext security(ModelSecurity rights) {
		return new SecurityContext() {
			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}

			@Override
			public ModelSecurity modelSecurity() {
				return rights;
			}
		};
	}

	/** A model that makes one call per turn and then answers with text. */
	private static final class ScriptedModel implements LLMProvider {

		private final ToolCall[] _calls;

		private int _turn;

		ScriptedModel(ToolCall... calls) {
			_calls = calls;
		}

		@Override
		public void stream(ProviderRequest request, StreamHandler handler) {
			int turn = _turn++;
			List<ContentPart> content = new ArrayList<>();
			handler.onEvent(new StreamEvent.StreamStart());
			if (turn < _calls.length) {
				ToolCall call = _calls[turn];
				content.add(call);
				handler.onEvent(new StreamEvent.ToolCallStart(0, call.id(), call.name()));
				handler.onEvent(new StreamEvent.ToolCallDelta(0, call.arguments()));
				handler.onEvent(new StreamEvent.ToolCallEnd(0));
			} else {
				content.add(new TextContent("Done."));
				handler.onEvent(new StreamEvent.TextStart(0));
				handler.onEvent(new StreamEvent.TextDelta(0, "Done."));
				handler.onEvent(new StreamEvent.TextEnd(0));
			}
			handler.onEvent(new StreamEvent.MessageComplete("scripted-" + turn, request.model(),
				turn < _calls.length ? "tool_use" : "end_turn", TokenUsage.EMPTY, content));
		}
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestIndexTools.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
