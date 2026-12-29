/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.core.agent.AgentRuntimeService.AllAgentNameOptions;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.ai.core.execution.UsageScope;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.limits.RunLimitExceededException;
import com.top_logic.ai.core.security.ToolSecurityException;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.layout.form.values.edit.annotation.Options;

/**
 * Gives a chat a fitting title after its first answer.
 *
 * <p>
 * A chat starts with the beginning of its first message as its title. Once that message is answered,
 * the configured agent formulates a title from the message and the answer. This happens once per
 * chat and beside the conversation: the answer does not wait for it, and it shows nowhere but in the
 * title. A chat somebody renamed in the meantime keeps that name, as does a chat that was created
 * with a title of its own.
 * </p>
 *
 * <p>
 * When no title comes about, the chat keeps the beginning of its first message.
 * </p>
 */
@Label("Chat titles")
@ServiceCategory.Of(AICategory.class)
public class ChatTitleService extends ConfiguredManagedClass<ChatTitleService.Config<?>> {

	/** How much of the message and of the answer the agent gets, in characters each. */
	static final int MAX_INPUT_CHARS = 4_000;

	/** Stands where a text given to the agent was cut. */
	static final String CUT_MARK = "\n[...]";

	/** Block of the agent's input that holds the first message. */
	static final String MESSAGE_TAG = "user_message";

	/** Block of the agent's input that holds the names of the files of the first message. */
	static final String FILES_TAG = "attached_files";

	/** Block of the agent's input that holds the answer. */
	static final String ANSWER_TAG = "assistant_answer";

	/** The start of a tag of the agent's input within a text, which must not end its block. */
	private static final Pattern TAG_IN_TEXT = Pattern.compile(
		"<(?=\\s*/?\\s*(?:" + MESSAGE_TAG + "|" + FILES_TAG + "|" + ANSWER_TAG + "))", Pattern.CASE_INSENSITIVE);

	/**
	 * Configuration of {@link ChatTitleService}.
	 */
	public interface Config<I extends ChatTitleService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Configuration name of {@link #getAgent()}.
		 */
		String AGENT = "agent";

		/**
		 * The agent that formulates the title of a chat from its first message and the answer.
		 *
		 * <p>
		 * If empty, a chat keeps the beginning of its first message as its title.
		 * </p>
		 */
		@Name(AGENT)
		@Label("Title agent")
		@Options(fun = AllAgentNameOptions.class)
		@Nullable
		String getAgent();
	}

	/**
	 * The first message of a chat and what it was answered.
	 *
	 * @param session
	 *        The chat.
	 * @param provisionalTitle
	 *        The title the chat has from its first message, see {@link ChatTitles#provisional(String)}.
	 * @param message
	 *        The message as it was sent; empty for a message of files only.
	 * @param files
	 *        The names of the files the message carried.
	 * @param answer
	 *        The answer.
	 */
	record FirstExchange(AgentSession session, String provisionalTitle, String message, List<String> files,
			String answer) {
		// Pure data.
	}

	/**
	 * Creates a {@link ChatTitleService} from configuration.
	 */
	public ChatTitleService(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * The name of the agent that formulates the titles, <code>null</code> when chats keep the
	 * beginning of their first message, also while this service is not running.
	 */
	static String agent() {
		if (!Module.INSTANCE.isActive()) {
			return null;
		}
		String name = Module.INSTANCE.getImplementationInstance().getConfig().getAgent();
		return name == null || name.isBlank() ? null : name.strip();
	}

	/**
	 * Formulates the title of the chat on a chat worker and returns at once; does nothing when no
	 * agent is configured. Never fails.
	 *
	 * @param exchange
	 *        What the title is about.
	 * @param runContext
	 *        Runs a job with the rights and in the language of the account of the chat.
	 */
	static void start(FirstExchange exchange, Consumer<Runnable> runContext) {
		try {
			String agentName = agent();
			if (agentName == null) {
				return;
			}
			ChatRunExecutor.submit(() -> {
				try {
					runContext.accept(() -> title(agentName, exchange, titler(exchange)));
				} catch (RuntimeException ex) {
					logFailure(ex);
				}
			});
		} catch (ChatRunExecutor.NoRoom ex) {
			Logger.info("A chat keeps its provisional title: " + ex.getMessage(), ChatTitleService.class);
		} catch (RuntimeException ex) {
			logFailure(ex);
		}
	}

	/** Runs the agent for a title, whose cost belongs to the chat that gets it. */
	private static InfrastructureAgent.Invocation titler(FirstExchange exchange) {
		return InfrastructureAgent.bookedOn(
			new UsageScope(Purpose.TITLE, ExecutionRecorder.conversationIdOf(exchange.session())));
	}

	/**
	 * Formulates the title of the chat and writes it, unless the chat has got another title than its
	 * provisional one meanwhile.
	 *
	 * @return Whether the title was written.
	 */
	static boolean title(String agentName, FirstExchange exchange, InfrastructureAgent.Invocation invocation) {
		try {
			String title = ChatTitles.formulated(invocation.run(agentName, input(exchange), new CancellationToken()));
			if (title == null) {
				Logger.warn("The agent '" + agentName + "' answered no usable chat title.", ChatTitleService.class);
				return false;
			}
			return ChatHistoryService.replaceTitle(exchange.session(), exchange.provisionalTitle(), title);
		} catch (ToolSecurityException | RunLimitExceededException ex) {
			// A decision of an administrator, no failure.
			Logger.info("A chat keeps its provisional title: " + ex.getMessage(), ChatTitleService.class);
			return false;
		} catch (RuntimeException ex) {
			logFailure(ex);
			return false;
		}
	}

	private static void logFailure(RuntimeException ex) {
		Logger.warn("A chat could not be given a title: " + ex.getMessage(), ex, ChatTitleService.class);
	}

	/** What the agent gets: the parts of the exchange, each in a block of its own. */
	static String input(FirstExchange exchange) {
		StringBuilder input = new StringBuilder();
		appendBlock(input, MESSAGE_TAG, ChatTitles.withoutContext(exchange.message()));
		appendBlock(input, FILES_TAG, String.join("\n", exchange.files()));
		appendBlock(input, ANSWER_TAG, exchange.answer());
		return input.toString();
	}

	private static void appendBlock(StringBuilder input, String tag, String text) {
		if (text.isBlank()) {
			return;
		}
		String content = ChatTitles.shorten(text.strip(), MAX_INPUT_CHARS, CUT_MARK);
		input.append('<').append(tag).append(">\n")
			.append(TAG_IN_TEXT.matcher(content).replaceAll("&lt;"))
			.append("\n</").append(tag).append(">\n");
	}

	/**
	 * Module for {@link ChatTitleService}.
	 */
	public static final class Module extends TypedRuntimeModule<ChatTitleService> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<ChatTitleService> getImplementation() {
			return ChatTitleService.class;
		}
	}

}
