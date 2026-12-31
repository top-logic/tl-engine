/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.top_logic.ai.tool.api.RunInfo;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.ToolPermissionFilter;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.agent.event.CompositeAgentEventListener;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.CostTotals;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.CancelSignalObserver;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.RunInfoBinding;
import com.top_logic.ai.core.execution.RunRecording;
import com.top_logic.ai.core.execution.WaitingCaller;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.limits.RunLimitExceededException;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.ResponseFormat;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.ai.core.provider.health.ModelAvailability;
import com.top_logic.ai.core.provider.health.ModelHealthMark;
import com.top_logic.ai.core.security.RoleAccessPolicy.Cause;
import com.top_logic.ai.core.security.RoleAccessPolicy.Decision;
import com.top_logic.ai.core.security.RunAuthorization;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.ai.core.tools.perception.BinaryPerception;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions for interacting with large language models.
 *
 * <p>
 * This class provides functional-style access to chat completions from TL-Script. All functions
 * use the tl-ai-core provider abstraction via {@link LLMProviderService}, {@link AgentFactory},
 * and {@link AgentLoop}.
 * </p>
 *
 * <p>
 * Example usage in TL-Script:
 * </p>
 *
 * <pre>
 * aiChat("What is TopLogic?")
 * </pre>
 *
 * <p>
 * What {@code aiChat} can ask a model for, what each provider makes of it, and how a run that never
 * answered is reported: the developer article {@code ai/script-and-scheduled-runs}.
 * </p>
 */
@ScriptPrefix("ai")
public class AIScriptFunctions extends TLScriptFunctions {

	/** The media type of a PDF, as every provider request builder expects to see it. */
	private static final String PDF_MEDIA_TYPE = "application/pdf";

	/** No-op listener for TL-Script invocations, which have no event consumer. */
	private static final AgentEventListener NO_LISTENER = event -> {
		// TL-Script functions have no streaming surface.
	};

	/**
	 * Name of the argument of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} that sets the
	 * output limit of the call; the name of its Java parameter, from which TL-Script takes it.
	 */
	public static final String MAX_TOKENS_ARGUMENT = "maxTokens";

	/**
	 * Name of the argument of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} that
	 * sets how much the model reasons; the name of its Java parameter, from which TL-Script takes it.
	 */
	public static final String REASONING_EFFORT_ARGUMENT = "reasoningEffort";

	/**
	 * Name of the argument that names the object a run is about, of
	 * {@link #chat(List, String, Object, Collection, Integer, String, TLObject)},
	 * {@link #callTool(String, Map, TLObject)}, {@link #agentChat(String, Object, TLObject)} and
	 * {@link #agentChatAsync(String, Object, TLObject)}; the name of their Java parameter, from which
	 * TL-Script takes it.
	 *
	 * @see #runSubject()
	 */
	public static final String SUBJECT_ARGUMENT = "subject";

	/** The agent name a run of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} is recorded with. */
	static final String CHAT_AGENT_NAME = "ai.chat";

	/** Key of a {@link #modelCatalog()} row: the name of the configured provider. */
	public static final String MODEL_PROVIDER = "provider";

	/** Key of a {@link #modelCatalog()} row: the name of the model. */
	public static final String MODEL_NAME = "model";

	/**
	 * Key of a {@link #modelCatalog()} row: where the metadata of the model comes from, a
	 * {@link ResolvedModel.Origin}.
	 */
	public static final String MODEL_ORIGIN = "origin";

	/** Key of a {@link #modelCatalog()} row: the context window in tokens, a {@link Long}. */
	public static final String MODEL_CONTEXT_WINDOW = "contextWindow";

	/** Key of a {@link #modelCatalog()} row: the maximum output per response in tokens, a {@link Long}. */
	public static final String MODEL_MAX_OUTPUT = "maxOutput";

	/** Key of a {@link #modelCatalog()} row: US dollars per million input tokens, a {@link Double}. */
	public static final String MODEL_INPUT_PRICE = "inputPrice";

	/** Key of a {@link #modelCatalog()} row: US dollars per million output tokens, a {@link Double}. */
	public static final String MODEL_OUTPUT_PRICE = "outputPrice";

	/** Key of a {@link #modelCatalog()} row: US dollars per million cache-read tokens, a {@link Double}. */
	public static final String MODEL_CACHE_READ_PRICE = "cacheReadPrice";

	/** Key of a {@link #modelCatalog()} row: US dollars per million cache-write tokens, a {@link Double}. */
	public static final String MODEL_CACHE_WRITE_PRICE = "cacheWritePrice";

	/** Key of a {@link #modelCatalog()} row: whether the model reasons before answering, a {@link Boolean}. */
	public static final String MODEL_REASONING = "reasoning";

	/** Key of a {@link #modelCatalog()} row: whether the model calls tools, a {@link Boolean}. */
	public static final String MODEL_TOOL_CALL = "toolCall";

	/** Key of a {@link #modelCatalog()} row: whether the model accepts attachments, a {@link Boolean}. */
	public static final String MODEL_ATTACHMENT = "attachment";

	/**
	 * Key of a {@link #modelCatalog()} row: the reasoning effort levels the provider accepts for the
	 * model, a {@link List} of {@link String}; absent if there are none.
	 */
	public static final String MODEL_REASONING_LEVELS = "reasoningLevels";

	/**
	 * Key of a {@link #modelCatalog()} row: whether the reasoning of the model can be switched on and
	 * off, a {@link Boolean}.
	 */
	public static final String MODEL_REASONING_SWITCH = "reasoningSwitch";

	/**
	 * Key of a {@link #modelCatalog()} row: whether the model accepts a token budget for its
	 * reasoning, a {@link Boolean}.
	 */
	public static final String MODEL_REASONING_BUDGET = "reasoningBudget";

	/** Key of a {@link #modelCatalog()} row: the least reasoning budget in tokens, a {@link Long}. */
	public static final String MODEL_REASONING_MIN_BUDGET = "reasoningMinBudget";

	/** Key of a {@link #modelCatalog()} row: the greatest reasoning budget in tokens, a {@link Long}. */
	public static final String MODEL_REASONING_MAX_BUDGET = "reasoningMaxBudget";

	/**
	 * Key of a {@link #modelCatalog()} row: whether the model answers in a requested JSON structure,
	 * a {@link Boolean}.
	 */
	public static final String MODEL_STRUCTURED_OUTPUT = "structuredOutput";

	/** Key of a {@link #modelCatalog()} row: the end of the training data, a text like "2025-03-31". */
	public static final String MODEL_KNOWLEDGE_CUTOFF = "knowledgeCutoff";

	/** Key of a {@link #modelCatalog()} row: the release date of the model, a text like "2025-05-22". */
	public static final String MODEL_RELEASE_DATE = "releaseDate";

	/**
	 * Key of a {@link #modelCatalog()} row: the lifecycle status the catalog reports
	 * ({@code alpha}, {@code beta}, {@code deprecated}); absent for a generally available model.
	 */
	public static final String MODEL_STATUS = "status";

	/**
	 * Key of the {@link #modelCatalogStatus()} map: where the applied catalog comes from, a
	 * {@link CatalogStatus.Source}.
	 */
	public static final String CATALOG_SOURCE = "source";

	/**
	 * Key of the {@link #modelCatalogStatus()} map: when the applied catalog was downloaded, a
	 * {@link Date}; absent for the bundled copy.
	 */
	public static final String CATALOG_UPDATED_AT = "updatedAt";

	/**
	 * Key of the {@link #modelCatalogStatus()} map: the URL the applied catalog was downloaded
	 * from, or for the bundled copy the URL an update downloads from.
	 */
	public static final String CATALOG_URL = "url";

	/**
	 * Key of the {@link #modelCatalogStatus()} map: when the metadata in use was installed in the
	 * running service, a {@link Date}.
	 */
	public static final String CATALOG_INSTALLED_AT = "installedAt";

	/** The TL-Script name of {@link #agentRunStatus(Object, boolean)}, for the log of a denial. */
	private static final String RUN_STATUS_FUNCTION = "aiAgentRunStatus";

	/** The TL-Script name of {@link #agentRunResult(Object, boolean)}, for the log of a denial. */
	private static final String RUN_RESULT_FUNCTION = "aiAgentRunResult";

	/** The TL-Script name of {@link #agentRunError(Object, boolean)}, for the log of a denial. */
	private static final String RUN_ERROR_FUNCTION = "aiAgentRunError";

	/** The TL-Script name of {@link #agentRunTranscript(Object, boolean)}, for the log of a denial. */
	private static final String RUN_TRANSCRIPT_FUNCTION = "aiAgentRunTranscript";

	/** The TL-Script name of {@link #agentRunCancel(Object, boolean)}, for the log of a denial. */
	private static final String RUN_CANCEL_FUNCTION = "aiAgentRunCancel";

	/**
	 * Returns a list of all available model names from the {@link LLMProviderService}.
	 *
	 * <p>
	 * Model names can be passed to the {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} function to
	 * select which AI model to use. The returned list maintains a consistent order across calls.
	 * </p>
	 *
	 * @return An immutable list of the names of all models the providers offer.
	 *
	 * @see LLMProviderService#getModelNames()
	 */
	public static List<String> models() {
		return LLMProviderService.getInstance().getModelNames();
	}

	/**
	 * Returns a list of all available tool names from the {@link ToolRegistryService}.
	 *
	 * <p>
	 * Tool names are in the qualified format {@code factory-name__tool-name}. These names, like the
	 * form {@code factory-name.tool-name} used in the configuration, can be passed to
	 * the {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} function to make tools available
	 * to the AI agent.
	 * </p>
	 *
	 * @return A list of all registered tool names.
	 */
	public static List<String> tools() {
		return new ArrayList<>(ToolRegistryService.getInstance().getToolNames());
	}

	/**
	 * Retrieves detailed information about a registered tool.
	 *
	 * <p>
	 * This function returns metadata about a tool including its name, description, and parameter
	 * schema. The tool is identified by its qualified name in the format
	 * {@code factory-name.tool-name}.
	 * </p>
	 *
	 * <p>
	 * The returned map contains:
	 * </p>
	 * <ul>
	 * <li>{@code name} - The tool's name</li>
	 * <li>{@code qualifiedName} - The tool's fully qualified name</li>
	 * <li>{@code description} - A description of what the tool does</li>
	 * <li>{@code inputSchemaJson} - The JSON Schema string for tool parameters</li>
	 * </ul>
	 *
	 * @param toolName
	 *        The qualified name of the tool.
	 * @return A map containing the tool's metadata with the structure described above, or
	 *         {@code null} if the tool is not found.
	 */
	public static Map<String, Object> toolInfo(String toolName) {
		Tool tool = ToolRegistryService.getInstance().getTool(toolName);

		if (tool == null) {
			return null;
		}

		ToolSchema schema = tool.schema();

		Map<String, Object> result = new HashMap<>();
		result.put("name", schema.name());
		result.put("qualifiedName", toolName);
		result.put("description", schema.description());
		result.put("inputSchemaJson", schema.inputSchemaJson());

		return result;
	}

	/**
	 * What the agent run the calling code is part of is.
	 *
	 * <p>
	 * Readable from the implementation of a configured script tool, which is executed inside a tool
	 * call, and from any TL-Script that runs beneath an agent - a script tool's body, a configured
	 * function it calls, a listener. It is the same record a Java tool reads through its execution
	 * context.
	 * </p>
	 *
	 * <p>
	 * The map has these keys, every one of which may be <code>null</code>:
	 * </p>
	 * <ul>
	 * <li>{@code runId} - This run. A new one per chat message.</li>
	 * <li>{@code conversationId} - The conversation all runs of one chat share.</li>
	 * <li>{@code agentName} - The agent handling the run.</li>
	 * <li>{@code model} / {@code provider} - What it talks to.</li>
	 * <li>{@code executionId} - The persistent execution row of this run, for handing to a service
	 * that resolves it.</li>
	 * <li>{@code delegationDepth} - How deep in a delegation chain this run sits; zero at the top.</li>
	 * </ul>
	 *
	 * <p>
	 * Outside an agent run every value is <code>null</code> and the depth is zero.
	 * </p>
	 *
	 * @return A map with the keys described above; never <code>null</code>.
	 */
	public static Map<String, Object> runInfo() {
		RunInfo run = RunInfoBinding.current();

		Map<String, Object> result = new HashMap<>();
		result.put("runId", run.runId());
		result.put("conversationId", run.conversationId());
		result.put("agentName", run.agentName());
		result.put("model", run.model());
		result.put("provider", run.provider());
		result.put("executionId", run.executionId());
		result.put("delegationDepth", Integer.valueOf(run.delegationDepth()));
		return result;
	}

	/**
	 * The object that the run which executes the calling script is about.
	 *
	 * <p>
	 * For the script of a tool: it gets from the model only the arguments that the model chooses, and
	 * from this function the object that the caller of the run named. A limit of what the tool reads or
	 * changes belongs to the object of the run and not to an argument, because the content of a
	 * document can make a model send a wrong argument.
	 * </p>
	 *
	 * <p>
	 * The function answers in each run about an object: of
	 * {@link #chat(List, String, Object, Collection, Integer, String, TLObject)},
	 * {@link #agentChat(String, Object, TLObject)} and
	 * {@link #agentChatAsync(String, Object, TLObject)} with the argument {@code subject}, of a chat
	 * about an object, of a scheduled task with a subject, of a request of another application about
	 * an object, and in a tool that {@link #callTool(String, Map, TLObject)} calls with the argument
	 * {@code subject}. A delegate, a subagent and a run that the script of a tool starts have the
	 * object of the run that starts them, unless the script
	 * names another one.
	 * </p>
	 *
	 * <p>
	 * Example of the script of a tool that lists the categories of the project of a ticket:
	 * </p>
	 *
	 * <pre>
	 * aiRunSubject().get(`my.module:Ticket#project`).get(`my.module:Project#categories`)
	 * </pre>
	 *
	 * <p>
	 * The call that offers this tool to the model:
	 * </p>
	 *
	 * <pre>
	 * aiChat([$text], tools: ["my-tools.listCategories"], subject: $ticket)
	 * </pre>
	 *
	 * @return The object, or {@code null} outside a run, in a run about no object, if the account of the
	 *         run may not read the object, and if the object was deleted in the meantime. A tool that
	 *         needs the object for a limit must treat {@code null} as "nothing is allowed".
	 * @see RunSecurity#readableSubject(SecurityContext)
	 */
	@SideEffectFree
	public static TLObject runSubject() {
		SecurityContext run = RunSecurityBinding.current();
		return run == null ? null : RunSecurity.readableSubject(run);
	}

	/**
	 * Invokes a tool manually with the given parameters.
	 *
	 * <p>
	 * This function allows direct invocation of registered tools from TL-Script. The tool is
	 * identified by its qualified name in the format {@code factory-name.tool-name}. A tool that a
	 * person has to confirm at every call is refused, because a script asks nobody.
	 * </p>
	 *
	 * <p>
	 * If the work that calls this function is cancelled, e.g. a job or a scheduled task, the tool is
	 * cancelled too, and the call ends as cancelled.
	 * </p>
	 *
	 * @param toolName
	 *        The qualified name of the tool to invoke.
	 * @param parameters
	 *        A map of parameter names to values, or null if the tool has no parameters.
	 * @param subject
	 *        The object the call is about; optional. The script of the tool reads it with
	 *        {@link #runSubject()}. Without Read on it, the call has no subject. In a script of an
	 *        agent run, the call has the subject of that run if the script names none, and the named
	 *        object only if that run may read it.
	 * @return The result of the tool execution as a string.
	 * @see #runSubject()
	 */
	public static String callTool(String toolName, Map<String, Object> parameters, TLObject subject) {
		Tool tool = ToolRegistryService.getInstance().getTool(toolName);

		if (tool == null) {
			return "Error: Tool '" + toolName + "' not found. Available tools: "
				+ String.join(", ", ToolRegistryService.getInstance().getToolNames());
		}

		ToolContext context = ToolContext.forCurrentUser(subject);
		WaitingCaller caller = WaitingCaller.connect(context.cancellationToken());
		try (AgentEnvironment env = AgentEnvironment.openEphemeral(context.cancellationToken())) {
			// This function dispatches a tool directly, bypassing the agent loop and therefore the
			// loop's invocation gate. Apply the same tool authorization here, or a Script Console user
			// would have a path to every registered tool regardless of what their roles grant.
			if (!context.security().hasToolPermission(tool)) {
				String reason = context.security().toolDenialReason(tool);
				return "Error invoking tool '" + toolName + "': " + (reason != null
					? reason
					: "Permission denied: you do not have access to tool '" + toolName + "'.");
			}
			String unconfirmable = ToolPermissionFilter.unconfirmableReason(tool, context);
			if (unconfirmable != null) {
				return "Error invoking tool '" + toolName + "': " + unconfirmable;
			}
			Map<String, Object> args = parameters != null ? parameters : Map.of();
			ToolResult result = ToolExecutions.execute(tool, args, context);
			if (result.failed()) {
				// A tool may report the cancellation it met as a failed call.
				caller.checkCancelled();
			}
			return result.text();
		} catch (Exception ex) {
			// The abort of the caller is no answer of the tool.
			caller.checkCancelled(ex);
			return "Error invoking tool '" + toolName + "': " + ex.getMessage();
		} finally {
			caller.close();
			context.transaction().close();
		}
	}

	/**
	 * Sends a multi-turn conversation to a chat completion provider.
	 *
	 * <p>
	 * Messages can be strings, maps with role/content, or lists. Content can be text strings or a
	 * binary attachment carrying text, an image or a PDF document. An attachment of any other
	 * content type is refused, naming it: no model provider can carry it.
	 * </p>
	 *
	 * <p>
	 * The model is told the name of the binary data of an image or a PDF document, so that the text
	 * of a message can refer to a file by its name.
	 * </p>
	 *
	 * <p>
	 * The call is recorded as a run of the acting account: the messages, the thinking the provider
	 * reports, the tool calls and the answer, also when the call fails or its answer is cut off. An
	 * attachment is recorded by its name and content type, without its content.
	 * </p>
	 *
	 * <p>
	 * If the work that calls this function is cancelled, e.g. a job or a scheduled task, the call ends
	 * as cancelled without waiting for the answer of the model, and its run is recorded as cancelled.
	 * </p>
	 *
	 * <p>
	 * A call about an object names it as {@code subject}. The script of a tool reads it with
	 * {@link #runSubject()}, for example to offer only the categories of the project of a ticket. The
	 * model is not told the object: what it must know stands in the messages. In a script of an agent
	 * run, for example the script of a tool, the call has the subject of that run if the script names
	 * none, and the named object only if that run may read it.
	 * </p>
	 *
	 * <p>
	 * Example usage in TL-Script, a classification that needs no thinking:
	 * </p>
	 *
	 * <pre>
	 * aiChat(["Is this message a complaint? Answer only with yes or no.", $text], reasoningEffort: "none")
	 * </pre>
	 *
	 * @param messages
	 *        A list of messages. Each message can be:
	 *        <ul>
	 *        <li>String: Treated as user text message</li>
	 *        <li>Map with "role" and "content": Explicit role (system/user/assistant). Content can
	 *        be string, binary data, or a list of mixed content.</li>
	 *        <li>Binary data: Treated as user image/document message</li>
	 *        </ul>
	 * @param model
	 *        The model to use, written {@code provider/model} or only {@code model} (see
	 *        {@link ModelRef}), or {@code null} to use the
	 *        {@link AgentRuntimeService#defaultTarget() default model}. A model two providers
	 *        expose must name the provider. The call acts as the account
	 *        that executed the script, and the section &lt;model-access&gt; of the tool access
	 *        policy decides which models this account may use: the default model takes the place
	 *        of the model of an agent, so another model needs a grant.
	 * @param responseFormat
	 *        The response format specification, which reaches the provider's request. Can be:
	 *        <ul>
	 *        <li>{@code null}: No specific format requirement</li>
	 *        <li>String {@code "text"}: the provider default</li>
	 *        <li>String {@code "json"}: some JSON object, with nothing saying which. Not every
	 *        provider has such a mode - Anthropic has not - and one that has not refuses the
	 *        call.</li>
	 *        <li>Map with {@code "schema"} (the JSON schema the answer must satisfy), and
	 *        optionally {@code "name"} (what the provider registers the schema under, default
	 *        {@code "response"}) and {@code "strict"} (whether the provider must reject its own
	 *        output when it does not validate, default {@code false}). This is the shape worth
	 *        using: a JSON mode still lets the model choose its own field names.</li>
	 *        </ul>
	 * @param tools
	 *        A collection of qualified tool names to make available to the AI agent (e.g.,
	 *        {@code ["mytools.calculateSum", "texttools.formatText"]}), or {@code null} to provide
	 *        no tools. The function {@link #tools() aiTools()} lists the names of the available tools; an
	 *        unknown name is an error. A tool that the acting account may not use is not offered to
	 *        the model.
	 * @param maxTokens
	 *        The most tokens the model may answer with, its thinking included, or {@code null} for
	 *        the output limit of the model. A number above the output limit of the model is cut to
	 *        it. Without this argument the output limit of the model in the model catalog applies,
	 *        which {@code max-output} in &lt;model-overrides&gt; of the LLM provider service sets for
	 *        a model the catalog does not list; a model without known output limit is asked without
	 *        limit where the protocol of its provider allows that, and otherwise for what its context
	 *        window leaves beside the input.
	 * @param reasoningEffort
	 *        How much the model is wished to reason before it answers: {@code "none"},
	 *        {@code "minimal"}, {@code "low"}, {@code "medium"}, {@code "high"}, {@code "xhigh"} or
	 *        {@code "max"}. The scale is the same for every model. A model that does not offer the
	 *        wished effort gets the nearest one it offers. For a model whose reasoning cannot be
	 *        controlled, the call runs without the setting. The log tells both. Without this
	 *        argument or with {@code null}, the request does not mention the reasoning, and the model
	 *        decides.
	 * @param subject
	 *        The object the call is about; optional. Without Read on it, the call has no subject.
	 * @return The assistant's response text.
	 * @throws TopLogicException
	 *         If {@code maxTokens} is zero or negative, if {@code reasoningEffort} is not on the
	 *         scale, if {@code responseFormat} is none of the
	 *         listed formats, if {@code tools} contains unknown names, naming all of them, or if the
	 *         acting account may not use the model, with the reason of the policy, before any request
	 *         is sent. If the run did not
	 *         reach an answer - an HTTP error, a stream error, a refusal, a cancellation or an
	 *         exhausted turn budget - carrying the provider's error kind and message. If the answer
	 *         was cut off at the output limit, also after some text, naming the limit, where it
	 *         comes from and how many tokens went into thinking, if the provider reports it; if it was cut off because input and answer fill the context window of the
	 *         model, saying so, since a higher limit does not help there. It never returns the empty
	 *         string for a failed call: a caller cannot tell that apart from a model that answered
	 *         nothing. A call with tools whose turn
	 *         spends the rest of the budget of the account stops after that turn, before the next
	 *         request, and fails with the reason {@code BUDGET_EXHAUSTED}. An admitted call always
	 *         gets its first turn.
	 * @throws RunLimitExceededException
	 *         If the acting account already has as many runs going as it may, or has spent its
	 *         budget. A call of this function is a run of the account under these limits, also when
	 *         it is made inside another run. The model is not called.
	 * @see #runSubject()
	 * @see ToolContext#forCurrentUser(TLObject)
	 */
	public static String chat(List<Object> messages, String model, Object responseFormat,
			Collection<String> tools, Integer maxTokens, String reasoningEffort, TLObject subject) {
		int outputLimit = outputLimit(maxTokens);
		ReasoningEffort effort = ReasoningEffort.parse(reasoningEffort);
		ResponseFormat format = toResponseFormat(responseFormat);
		ToolCatalog toolRegistry = toToolCatalog(tools);
		LLMProviderService registry = LLMProviderService.getInstance();
		AgentRuntimeService runtime = AgentRuntimeService.getInstance();
		// Also for a call that names a model: the policy decides against the default model. Without a
		// default model no provider is available, and the call fails here, naming the missing secrets.
		ModelRef defaultTarget = runtime != null ? runtime.defaultTarget() : null;
		String defaultModel = defaultTarget != null ? defaultTarget.model() : null;
		ModelRef requested = model != null ? ModelRef.parse(model) : defaultTarget;
		// Resolved before anything else: the policy decides on the model name, and only a resolved
		// reference names the model as its provider knows it.
		ModelRef target = requested == null ? null : registry.resolve(requested);
		String modelName = target == null ? null : target.model();

		// Build system prompt and user messages from the input
		String systemPrompt = null;
		List<InputMessage> input = new ArrayList<>();

		for (Object message : messages) {
			if (message instanceof Map<?, ?> map) {
				String role = (String) map.get("role");
				Object content = map.get("content");

				switch (role.toLowerCase()) {
					case "system":
						systemPrompt = toString(content);
						break;
					case "user":
						input.add(userInput(content));
						break;
					case "assistant":
						input.add(assistantInput(content));
						break;
					default:
						throw new IllegalArgumentException(
							"Unknown role: " + role + ". Must be 'system', 'user', or 'assistant'.");
				}
			} else {
				input.add(userInput(message));
			}
		}
		Conversation conversation = new Conversation();
		input.forEach(message -> conversation.add(message.message()));

		ToolContext context = ToolContext.forCurrentUser(subject);
		WaitingCaller caller = WaitingCaller.connect(context.cancellationToken());
		try (AgentEnvironment env = AgentEnvironment.openEphemeral(context.cancellationToken())) {
			// Before the provider is built: a call the account may not make costs no round trip.
			refuseModel(context.security().runAuthorization(), modelName, defaultModel);
			// This call builds its own loop and does not pass AgentFactory.runAgent, where an agent run is
			// admitted. Without the admission here, a script could call the model after the account reached
			// its run limit or spent its budget. Released when the loop returns.
			// The security context is bound for the same reason: a script that the loop executes outside a
			// tool call, such as the commit message of a script tool, belongs to this run.
			try (RunSecurityBinding.Binding security = RunSecurityBinding.bind(context.security());
					RunLimits.Admission admission = RunLimits.admit(context)) {
				ToolContext admitted = context.withBudgetAllowance(admission.allowance());
				LLMProvider provider = registry.buildProvider(target);
				ModelInfo modelInfo = AgentFactory.modelInfo(target);
				Map<String, Object> modelOptions = effort == null ? Map.of()
					: Map.of(ProviderRequest.REASONING,
						ReasoningSetting.forModel(effort, target.toString(), modelInfo));

				AgentParams config = new AgentParams(
					modelName, systemPrompt != null ? systemPrompt : "",
					// A call without tools is one exchange. A call with tools needs the turns to use them:
					// the answer comes after the tool results, so a one-turn budget would stop the loop
					// with the tool calls made and nothing said.
					toolRegistry.tools().isEmpty() ? 1 : AgentRuntimeService.maxTurns(),
					// The loop combines it with the output limit of the model, as for an agent.
					outputLimit,
					modelOptions,
					modelInfo.limits().contextWindow(),
					AgentParams.DEFAULT_MAX_RETRIES, AgentParams.DEFAULT_TIMEOUT_SECONDS,
					// The system prompt is stated as the environment as well, which is recorded with the
					// run: it is no part of the conversation, so the transcript does not hold it.
					null, msg -> true, systemPrompt, null,
					format).withProvider(target.provider());

				AgentLoop loop = new AgentLoop(config, provider, toolRegistry);
				int messageCountBefore = conversation.size();

				recordInput(env.logListener().log(), input);
				AgentSession session = createScriptSession(CHAT_AGENT_NAME + " (" + target + ")");
				// The transcript is the whole log: the earlier turns of the input are part of the question
				// of this run, and no other run records them.
				AgentResult result;
				RunRecording recording;
				// A stop by the cancel marker of the record reaches this run as it does one of AgentRunner.
				try (CancelSignalObserver cancelObserver =
					new CancelSignalObserver(admitted.executionHandle(), admitted.cancellationToken(), session)) {
					recording = RunRecording.open(CHAT_AGENT_NAME, session, null, admitted.executionHandle(),
						() -> scriptTranscript(env),
						new CompositeAgentEventListener(env.logListener(), cancelObserver));
					try {
						result = loop.run(conversation, admitted, recording);
					} catch (RuntimeException ex) {
						recording.fail(ex, admitted.cancellationToken());
						throw ex;
					}
				}
				String response = AgentFactory.extractResponseText(conversation, messageCountBefore);
				recording.finish(response);
				// The run is recorded before this throws: a failed run is a row an administrator can
				// look at, and an exception the script cannot mistake for an empty answer.
				checkRunSucceeded(result);
				return response;
			}
		} catch (RuntimeException ex) {
			caller.checkCancelled(ex);
			throw ex;
		} finally {
			caller.close();
			context.transaction().close();
		}
	}

	/**
	 * The explicit output limit of a call of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)}.
	 *
	 * @param maxTokens
	 *        The argument {@value #MAX_TOKENS_ARGUMENT}, <code>null</code> if not given.
	 * @return The limit, {@link OutputLimit#NONE} if none is given.
	 * @throws TopLogicException
	 *         If the argument is zero or negative.
	 */
	static int outputLimit(Integer maxTokens) {
		if (maxTokens == null) {
			return OutputLimit.NONE;
		}
		if (maxTokens.intValue() <= 0) {
			throw new TopLogicException(
				I18NConstants.ERROR_MAX_TOKENS_NOT_POSITIVE__ARGUMENT_VALUE.fill(MAX_TOKENS_ARGUMENT, maxTokens));
		}
		return maxTokens.intValue();
	}

	/**
	 * The tools a call of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} names.
	 *
	 * @param toolNames
	 *        The qualified names of the tools, in one of the forms
	 *        {@link ToolRegistryService#getTool(String)} accepts. <code>null</code> or empty for no
	 *        tools; the {@link ToolRegistryService} is not needed then.
	 * @return The {@link ToolCatalog#freeze() frozen} catalog of the tools.
	 * @throws TopLogicException
	 *         If there is no tool for some of the names. The message lists all of them.
	 */
	static ToolCatalog toToolCatalog(Collection<String> toolNames) {
		ToolCatalog result = new ToolCatalog();
		if (toolNames != null && !toolNames.isEmpty()) {
			ToolRegistryService registry = ToolRegistryService.getInstance();
			List<String> unknown = new ArrayList<>();
			for (String toolName : toolNames) {
				Tool tool = registry.getTool(toolName);
				if (tool == null) {
					unknown.add(toolName);
				} else {
					result.register(tool);
				}
			}
			if (!unknown.isEmpty()) {
				throw new TopLogicException(
					I18NConstants.ERROR_UNKNOWN_TOOLS__NAMES.fill(String.join(", ", unknown)));
			}
		}
		return result.freeze();
	}

	/**
	 * Refuses a call of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} on a model the acting account
	 * may not use.
	 *
	 * <p>
	 * The rule of {@code <model-access>} for an agent run, with the default model in the place of the
	 * model of the agent: such a call has no agent. The default model is therefore permitted unless a
	 * role denies it, and another model needs a grant. Both cases are one question to the policy, and
	 * not {@link RunAuthorization#assignedModelRefusal(String)} for the default model: that one reports
	 * a denied default model as the model of an agent.
	 * </p>
	 *
	 * @param authorization
	 *        What the acting account may run.
	 * @param modelName
	 *        The model the call runs on.
	 * @param defaultModel
	 *        The default model of the installation; <code>null</code> only while the agent runtime is
	 *        not running, and then every model needs a grant.
	 * @throws TopLogicException
	 *         With the reason of the policy, if the account may not use the model.
	 */
	private static void refuseModel(RunAuthorization authorization, String modelName, String defaultModel) {
		Decision.Denied denied = authorization.modelRefusal(modelName, defaultModel);
		if (denied == null) {
			return;
		}
		// The sentence of the policy for this cause names the model of the agent.
		ResKey reason = denied.cause() == Cause.NOT_THE_AGENTS
			? I18NConstants.ERROR_MODEL_NOT_THE_DEFAULT__MODEL.fill(denied.name())
			: denied.reason();
		throw new TopLogicException(reason);
	}

	/**
	 * Translates the {@code responseFormat} argument of {@link #chat(List, String, Object, Collection, Integer, String, TLObject)}
	 * into the typed {@link ResponseFormat} the provider request carries.
	 *
	 * @param responseFormat
	 *        {@code null}, the string {@code "text"} or {@code "json"}, a map describing a JSON
	 *        schema, or a {@link ResponseFormat} already.
	 * @return The requested format, or {@code null} when nothing was requested.
	 * @throws TopLogicException
	 *         If the argument is neither of those, or a schema map carries no schema. Refused where
	 *         it is written rather than dropped: a caller that asked for JSON and receives prose has
	 *         no way to tell that its request was ignored.
	 */
	static ResponseFormat toResponseFormat(Object responseFormat) {
		if (responseFormat == null) {
			return null;
		}
		if (responseFormat instanceof ResponseFormat format) {
			return format;
		}
		if (responseFormat instanceof CharSequence text) {
			String name = text.toString().trim();
			if ("text".equalsIgnoreCase(name)) {
				return ResponseFormat.TEXT;
			}
			if ("json".equalsIgnoreCase(name)) {
				return ResponseFormat.JSON;
			}
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_RESPONSE_FORMAT__VALUE.fill(name));
		}
		if (responseFormat instanceof Map<?, ?> map) {
			Object schema = map.get("schema");
			if (!(schema instanceof Map<?, ?> schemaMap)) {
				throw new TopLogicException(I18NConstants.ERROR_RESPONSE_FORMAT_WITHOUT_SCHEMA);
			}
			Object name = map.get("name");
			Object strict = map.get("strict");
			return ResponseFormat.jsonSchema(name == null ? null : name.toString(),
				stringKeyed(schemaMap), Boolean.TRUE.equals(strict) || "true".equals(strict));
		}
		throw new TopLogicException(
			I18NConstants.ERROR_UNKNOWN_RESPONSE_FORMAT__VALUE.fill(responseFormat.toString()));
	}

	/**
	 * The given map with {@link String} keys, as JSON has them.
	 */
	private static Map<String, Object> stringKeyed(Map<?, ?> map) {
		Map<String, Object> result = new LinkedHashMap<>();
		map.forEach((key, value) -> result.put(String.valueOf(key), value));
		return result;
	}

	/**
	 * Fails the script call when the run did not reach an answer.
	 *
	 * <p>
	 * Every stop reason but {@link StopReason#COMPLETE} is a failure here. The response text of
	 * such a run is the empty string, which a script cannot tell apart from a model that answered
	 * nothing - so the failure is raised, with the provider's own kind and message where there is
	 * one (Gitea #389). A run that ended at the output limit names the limit of its last request,
	 * also when the model wrote some text before, and the tokens its last answer spent on thinking,
	 * if the provider reported them; a run whose input and answer filled the context
	 * window says so instead.
	 * </p>
	 *
	 * @param result
	 *        What the loop reported; {@code null} is accepted as success (no loop ran).
	 */
	static void checkRunSucceeded(AgentResult result) {
		if (result == null || result.isComplete()) {
			return;
		}
		if (result.stopReason() == StopReason.OUTPUT_LIMIT) {
			// Also with text: an answer cut off is no answer, and a script cannot tell it is cut off.
			if (result.contextWindowFull()) {
				// A higher output limit would not help: the input is what has to shrink.
				throw new TopLogicException(I18NConstants.ERROR_CONTEXT_WINDOW_FULL);
			}
			throw new TopLogicException(outputLimitReached(result.outputLimit(), result.replyThinkingTokens()));
		}
		String kind = result.errorKind() != null ? result.errorKind() : result.stopReason().name();
		if (result.errorMessage() != null && !result.errorMessage().isBlank()) {
			throw new TopLogicException(
				I18NConstants.ERROR_RUN_FAILED__KIND_MESSAGE.fill(kind, result.errorMessage()));
		}
		throw new TopLogicException(I18NConstants.ERROR_RUN_WITHOUT_ANSWER__REASON.fill(kind));
	}

	/**
	 * What is wrong with an answer that was cut off at the output limit.
	 *
	 * @param outputLimit
	 *        The limit of the request, {@link OutputLimit#NONE} if it stated none.
	 * @param thinkingTokens
	 *        The tokens the answer spent on thinking, 0 if there were none or they are not known.
	 */
	private static ResKey outputLimitReached(int outputLimit, int thinkingTokens) {
		if (OutputLimit.isSet(outputLimit)) {
			return thinkingTokens > 0
				? I18NConstants.ERROR_OUTPUT_LIMIT_REACHED__TOKENS_THINKING.fill(Integer.valueOf(outputLimit),
					Integer.valueOf(thinkingTokens))
				: I18NConstants.ERROR_OUTPUT_LIMIT_REACHED__TOKENS.fill(Integer.valueOf(outputLimit));
		}
		return thinkingTokens > 0
			? I18NConstants.ERROR_MODEL_OUTPUT_LIMIT_REACHED__THINKING.fill(Integer.valueOf(thinkingTokens))
			: I18NConstants.ERROR_MODEL_OUTPUT_LIMIT_REACHED;
	}

	/**
	 * Runs a named agent from the {@link AgentFactory} registry with a single user message.
	 *
	 * <p>
	 * The agent is resolved by name from the {@code tl.ai.core:Agent} model instances. A fresh
	 * {@link Conversation} is created for each call; no conversation history is retained between
	 * invocations.
	 * </p>
	 *
	 * <p>
	 * The whole agent loop runs inline on the calling thread and blocks until the run finishes, which
	 * can take minutes. Called from a request, it holds that request (and its servlet thread) for the
	 * entire run.
	 * </p>
	 *
	 * <p>
	 * If the work that calls this function is cancelled, e.g. a job or a scheduled task, the call ends
	 * as cancelled without waiting for the agent, and its run is recorded as cancelled.
	 * </p>
	 *
	 * <p>
	 * <b>Not usable from the Script console. Use {@link #agentChatAsync(String, Object, TLObject)} there.</b> A
	 * request pins the knowledge-base revision it started at, and an inline run commits past it: the
	 * run's own {@link AgentSession}/{@link AgentExecution} records are committed out-of-band on the
	 * {@link AgentExecutionStore} writer thread, and any writing tool the agent calls commits as well.
	 * Merely recording the run is therefore enough. When the console then renders the result row, the
	 * cache refuses the request's now-stale revision and the request fails with
	 * {@code KnowledgeBaseRuntimeException: Session revision invalid: Expected 95 but got 89} (the
	 * revision numbers vary) - after the agent has already done its work. The symptom is a long hang
	 * followed by an internal error, not a lost run.
	 * </p>
	 *
	 * <p>
	 * Reading an async run back needs a <b>second</b> console execution: within the request that
	 * started it, {@link #agentRunStatus(Object, boolean)} returns {@code null} (not
	 * {@code RUNNING}) for the same revision-pinning reason, however long the script waits. See
	 * {@link #agentChatAsync(String, Object, TLObject)}.
	 * </p>
	 *
	 * <p>
	 * Acts as the account that executed the script: the run's {@link ToolContext} is built for the
	 * user bound to the calling thread, so every tool call is authorized against that account's roles
	 * and model access against that account's rights, and the call is refused outright when the
	 * calling thread has no user. There is no unrestricted mode to fall back to. A script has no
	 * approval surface, so the tool calls the account is permitted to make are auto-approved rather
	 * than confirmed by a human. Started by a script of an agent run, for example the script of a
	 * tool, the run keeps every limit of that run.
	 * </p>
	 *
	 * <p>
	 * A run about an object names it as {@code subject}. The agent reads it in the environment block
	 * of its run, as {@code - Subject:} with the identity of the object, if the account may read it.
	 * The script of a tool reads it with {@link #runSubject()}.
	 * The session of the run gets no subject. Started by a script of an agent run, the run has the
	 * subject of that run if the script names none, and the named object only if that run may read
	 * it.
	 * </p>
	 *
	 * <p>
	 * Example usage in TL-Script:
	 * </p>
	 *
	 * <pre>
	 * aiAgentChat("my-agent", "Summarize the latest changes.")
	 * aiAgentChat("my-agent", "Which tickets are still open here?", $project)
	 * </pre>
	 *
	 * @param agentName
	 *        The agent name as configured in the knowledge base.
	 * @param userMessage
	 *        The user message to send to the agent: a text, binary data, or a list of both, as in
	 *        {@link #chat(List, String, Object, Collection, Integer, String, TLObject)}.
	 * @param subject
	 *        The object the run is about; optional. Without Read on it, the run has no subject.
	 * @return The agent's final text response.
	 * @throws TopLogicException
	 *         If the run did not reach an answer, carrying the provider's error kind and message -
	 *         as {@link #chat(List, String, Object, Collection, Integer, String, TLObject)} does, and for the same reason.
	 * @see #agentChatAsync(String, Object, TLObject)
	 * @see ToolContext#forCurrentUser(TLObject)
	 */
	public static String agentChat(String agentName, Object userMessage, TLObject subject) {
		AgentFactory factory = AgentFactory.getInstance();
		InputMessage request = userInput(userMessage);
		Conversation conversation = new Conversation();
		conversation.add(request.message());

		// Acts as the account that executed the script, and refuses if the thread has none: a run that
		// cannot name its principal cannot be authorized.
		ToolContext context = ToolContext.forCurrentUser(subject);
		WaitingCaller caller = WaitingCaller.connect(context.cancellationToken());

		try (AgentEnvironment env = AgentEnvironment.openEphemeral(context.cancellationToken())) {
			recordInput(env.logListener().log(), List.of(request));
			AgentSession session = createScriptSession("ai.agentChat: " + agentName);
			AgentRunner.RecordedRun run = AgentRunner.run(agentName, conversation, null, context,
				NO_LISTENER, null, env.logListener().log(), session, null);
			checkRunSucceeded(run.result());
			return run.response();
		} catch (RuntimeException ex) {
			caller.checkCancelled(ex);
			throw ex;
		} finally {
			caller.close();
			context.transaction().close();
		}
	}

	/**
	 * Starts a named agent on a background thread and returns immediately with a handle.
	 *
	 * <p>
	 * Unlike {@link #agentChat(String, Object, TLObject)}, which runs the agent loop synchronously on the
	 * calling thread and blocks until it finishes, this function submits the run to the
	 * {@link SchedulerService} and returns right away. The return value is the session's persistent
	 * id as a plain {@link String} handle: poll it with {@link #agentRunStatus(Object, boolean)}
	 * and {@link #agentRunResult(Object, boolean)} to observe progress and retrieve the transcript
	 * once the run is {@code COMPLETE}.
	 * </p>
	 *
	 * <p>
	 * The background run runs in a sub-session derived from the calling user's (captured
	 * synchronously here on the calling thread, as it cannot be read off-thread), so the agent and
	 * its tools act as that user with that user's permissions, while the calling user's sub-session
	 * goes on serving its own interactions. A {@code BACKGROUND}-kind {@link AgentSession} is created up front
	 * so the caller always receives a usable handle; the execution record is created before the first
	 * model call, once the loop starts, and finalized with status and transcript when it ends
	 * (including on failure, recorded as {@code ERROR}).
	 * </p>
	 *
	 * <p>
	 * <b>Warning - unattended auto-approval:</b> a background run has no human to answer tool-approval
	 * prompts, so every tool call is auto-approved. An async run can therefore perform any
	 * write/destructive tool action (delete data, call external systems, ...) unattended. Only start
	 * async runs for agents you trust to act without supervision. An application that has configured
	 * a tool access policy can bound this: the run is additionally restricted to that policy's
	 * background allowlist, precisely because approval is the control it has lost. Started by a
	 * script of an agent run, for example the script of a tool, the async run also keeps every limit
	 * of that run, for example allow-writes="false" of an A2A request.
	 * </p>
	 *
	 * <p>
	 * <b>Caveat - detached transaction:</b> the background run commits in its own transaction,
	 * independent of the caller's. It cannot see the caller's uncommitted changes, and if this
	 * function is called from a business transaction that later rolls back, the agent (and its side
	 * effects) will still have run.
	 * </p>
	 *
	 * <p>
	 * <b>Poll the handle in a separate request.</b> The run stays invisible for the rest of the
	 * request that started it, however long that request sleeps: the session was committed at a
	 * revision newer than this request's pinned one, so the handle does not resolve here and
	 * {@link #agentRunStatus(Object, boolean)} returns {@code null} - not {@code RUNNING}. In the
	 * Script console this means two executions: one starts the run and keeps the handle, a later one
	 * reads status and result. Carry the handle over with
	 * {@code storeInSession}/{@code loadFromSession}, or paste it into the follow-up script.
	 * </p>
	 *
	 * <p>
	 * A run about an object names it as {@code subject}, as for
	 * {@link #agentChat(String, Object, TLObject)}. The object is taken here, on the calling thread,
	 * and is checked when the run starts. Started by a script of an agent run, the async run has the
	 * subject of that run if the script names none, and the named object only if that run may read
	 * it.
	 * </p>
	 *
	 * <p>
	 * Example usage in TL-Script. The first execution starts the run and keeps its handle:
	 * </p>
	 *
	 * <pre>
	 * {
	 *     handle = aiAgentChatAsync("my-agent", "Summarize the latest changes.");
	 *     $handle.storeInSession(key: "my-run");
	 *     $handle;
	 * }
	 * </pre>
	 *
	 * <p>
	 * A later execution, once the run has finished, reads it back:
	 * </p>
	 *
	 * <pre>
	 * {
	 *     handle = loadFromSession("my-run");
	 *     aiAgentRunStatus($handle) == "COMPLETE" ? aiAgentRunResult($handle) : null;
	 * }
	 * </pre>
	 *
	 * @param agentName
	 *        The agent name as configured in the knowledge base.
	 * @param userMessage
	 *        The user message to send to the agent: a text, binary data, or a list of both, as in
	 *        {@link #chat(List, String, Object, Collection, Integer, String, TLObject)}.
	 * @param subject
	 *        The object the run is about; optional. Without Read on it, the run has no subject.
	 * @return The session's persistent id as a {@link String} handle to poll for status and result.
	 * @throws IllegalStateException
	 *         If the calling thread has no usable sub-session to run as, or the
	 *         {@link AgentExecutionStore} is unavailable.
	 * @see com.top_logic.basic.thread.ThreadContextManager
	 * @see com.top_logic.ai.core.execution.model.AgentExecution
	 * @see AgentRunner
	 */
	public static String agentChatAsync(String agentName, Object userMessage, TLObject subject) {
		/*
		 * A String handle (rather than the live AgentSession wrapper) is returned deliberately: the
		 * session is committed out-of-band on the AgentExecutionStore writer thread at a revision
		 * newer than the caller's pinned request revision, so returning the wrapper would fail with
		 * DeletedObjectAccess wherever the caller's context accesses it in its older revision (e.g.
		 * the Script Console typing the result row). A String is revision-independent; the poll
		 * functions resolve it back to the session.
		 */
		// Capture the caller's sub-session synchronously: it lives on the calling thread and
		// cannot be read off-thread. The background run acts as this user in a sub-session derived
		// from it, since the caller's sub-session goes on serving its own interactions meanwhile.
		TLSubSessionContext callerSession = TLContextManager.getSubSession();
		if (callerSession == null) {
			throw new IllegalStateException(
				"aiAgentChatAsync requires an interactive user context, but the calling thread has "
					+ "no sub-session. It cannot be started from a system/background context.");
		}
		Person owner = callerSession.getPerson();
		if (owner == null) {
			throw new IllegalStateException(
				"aiAgentChatAsync requires an authenticated user, but the current sub-session has no "
					+ "associated person.");
		}

		if (!AgentExecutionStore.Module.INSTANCE.isActive()) {
			throw new IllegalStateException(
				"aiAgentChatAsync requires the AgentExecutionStore service, which is not active.");
		}
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session =
			store.createSession(AgentExecutionStore.SessionKind.BACKGROUND, owner,
				"ai.agentChatAsync: " + agentName,
				// The run auto-approves every tool call, see its tool context below.
				ApprovalMode.AUTO_APPROVE);

		Object messageContent = userMessage;
		// Read on the calling thread, as the sub-session is: the run whose script starts this one, if
		// any. The new run must not be wider than that run.
		SecurityContext outer = RunSecurityBinding.current();
		SchedulerService.getInstance().submit(() -> ThreadContextManager.inDerivedContext(callerSession,
			() -> runAsync(agentName, messageContent, subject, session, outer)));

		// Return the session's persistent id as a plain String rather than the live AgentSession
		// wrapper. The session was committed out-of-band on the store's writer thread at a revision
		// newer than the caller's pinned request revision, so the wrapper's tType()/attribute access
		// would throw DeletedObjectAccess in the older access revision (e.g. when the Script Console
		// types the result row). A String is revision-independent and has no tType(); the poll
		// functions resolve it back to the session via AgentExecutionStore.findSessionById.
		return KBUtils.getWrappedObjectName(session).toString();
	}

	/**
	 * The background body of {@link #agentChatAsync(String, Object, TLObject)}: runs the agent as the
	 * re-established user, in its own transaction, recording the execution against {@code session}.
	 *
	 * @param outer
	 *        The security context of the run whose script started this run, or <code>null</code> for a
	 *        script outside a run.
	 */
	private static void runAsync(String agentName, Object userMessage, TLObject subject, AgentSession session,
			SecurityContext outer) {
		InputMessage request = userInput(userMessage);
		Conversation conversation = new Conversation();
		conversation.add(request.message());

		// Own transaction lifecycle on the background thread, detached from any caller transaction.
		// Runs as the account that started it: agentChatAsync derived a sub-session of that account's on
		// this thread.
		ToolContext context = ToolContext.forDetachedRun(outer, TLContext.currentUser(),
			ExecutionRecorder.conversationIdOf(session), subject);

		try (AgentEnvironment env = AgentEnvironment.openEphemeral(context.cancellationToken())) {
			recordInput(env.logListener().log(), List.of(request));
			AgentRunner.run(agentName, conversation, null, context, NO_LISTENER, null,
				env.logListener().log(), session, null);
		} catch (Throwable ex) {
			// AgentRunner records ERROR itself once the loop has started (the recorder publishes the
			// execution to the context handle). If the run failed before that - e.g. the agent name
			// is unknown - no row exists yet, so record the failure here so it is not lost.
			if (context.executionHandle().get() == null) {
				recordEarlyFailure(session, agentName, ex);
			}
			Logger.error("Async agent run of '" + agentName + "' failed: " + ex.getMessage(), ex,
				AIScriptFunctions.class);
		} finally {
			context.transaction().close();
		}
	}

	/**
	 * Records an
	 * {@link com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus#ERROR}
	 * execution for a background run that failed before the agent loop started (and thus before
	 * {@link AgentRunner} could record it), so the failure is retrievable via the handle.
	 */
	private static void recordEarlyFailure(AgentSession session, String agentName, Throwable ex) {
		try {
			AgentExecutionStore store = AgentExecutionStore.getInstance();
			AgentExecution execution =
				store.beginExecution(session, UUID.randomUUID().toString(), agentName, null, null, null);
			store.finishExecution(execution, AgentExecutionStore.ExecutionStatus.ERROR,
				StopReason.ERROR, ExceptionUtil.reason(ex), null, null);
		} catch (RuntimeException recordEx) {
			Logger.error("Failed to record early failure of async agent run '" + agentName + "': "
				+ recordEx.getMessage(), recordEx, AIScriptFunctions.class);
		}
	}

	/**
	 * Starts a web research on a background thread and returns at once with a handle (#767).
	 *
	 * <p>
	 * The research is Albert's {@code tl-deep-research} skill: Albert plans sub-questions, research
	 * workers read the web in parallel, and Albert writes one report that links the pages the workers
	 * read. This function starts it without a chat window - from a script, or from a scheduled
	 * {@code ScriptTask}. The developer article {@code ai/deep-research} describes the run.
	 * </p>
	 *
	 * <p>
	 * <b>Where the report goes.</b> The run is recorded as a chat of the owner, titled "Research:" and
	 * the start of the question. The chat appears in the owner's chat list, and the owner reads the
	 * report there, with its footnotes, and as a document of the chat with its list of sources. {@link #agentRunResult(Object, boolean)} returns the same
	 * report for the handle; {@link #agentRunStatus(Object, boolean)} and
	 * {@link #agentRunCancel(Object, boolean)} work as for {@link #agentChatAsync(String, Object, TLObject)}.
	 * As there, read the handle in a later request than the one that started the run.
	 * </p>
	 *
	 * <p>
	 * <b>Nobody is there.</b> The run cannot ask a question, and it confirms its own tool calls. The
	 * background allowlist of the tool access policy bounds its tools, as for every unattended run;
	 * the workers need {@code egress} in it. The owner's token and money budget bound
	 * the run like a chat run. A run that the budget refuses calls no model and records the refusal as
	 * its answer.
	 * </p>
	 *
	 * <p>
	 * A research about an object names it as {@code subject}. Albert reads it in the environment block
	 * of the run, if the owner may read it, and the script of a tool reads it with
	 * {@link #runSubject()}. The chat of the research gets no subject. Started by a script of an agent
	 * run, for example the script of a tool, the research keeps every limit of that run, and has the
	 * subject of that run if the script names none, and the named object only if that run may read it.
	 * </p>
	 *
	 * <p>
	 * Example usage in TL-Script:
	 * </p>
	 *
	 * <pre>
	 * aiResearch("What did our three main competitors announce this month?", "deep")
	 * </pre>
	 *
	 * <p>
	 * From a scheduled {@code ScriptTask}, which runs without an account, name the owner:
	 * </p>
	 *
	 * <pre>
	 * aiResearch("Which new funding programmes for SMEs were announced this week?", "standard", "jdoe")
	 * </pre>
	 *
	 * @param question
	 *        What to research.
	 * @param effort
	 *        How thoroughly: {@code "quick"} (one worker), {@code "standard"} (three workers, the
	 *        default) or {@code "deep"} (five to eight workers, two further rounds).
	 * @param owner
	 *        The account the research acts as, whose budget it spends and whose chat list shows the
	 *        report: an account or its login name. Empty means the calling account. Only a call
	 *        without an account, such as a scheduled task, may name another account. In a script of an
	 *        agent run, the owner is always the account of that run.
	 * @param subject
	 *        The object the research is about; optional. Without Read on it, the run has no subject.
	 * @return The handle of the run: the persistent id of its chat, as a string.
	 * @throws TopLogicException
	 *         If the question is empty, the effort is unknown, no owner can be determined, or a user or
	 *         a script of an agent run names another account.
	 * @see #agentRunResult(Object, boolean)
	 */
	public static String research(String question, String effort, Object owner, TLObject subject) {
		return HeadlessResearch.start(question, effort, owner, subject);
	}

	/**
	 * Returns the status of an async agent run started with
	 * {@link #agentChatAsync(String, Object, TLObject)}.
	 *
	 * <p>
	 * The status is one of the
	 * {@link com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus} names
	 * ({@code RUNNING}, {@code COMPLETE}, {@code ERROR}, {@code CANCELLED}, {@code REJECTED}).
	 * While the run is still queued - a chat run that waits for a free worker has the status
	 * {@code WAITING} on record - or its recording has not yet become visible on the calling thread,
	 * {@code RUNNING} is returned.
	 * </p>
	 *
	 * <p>
	 * <b>Not in the request that started the run.</b> Called from the same request as
	 * {@link #agentChatAsync(String, Object, TLObject)}, this returns {@code null} rather than {@code RUNNING},
	 * however long the script waits in between: the run's session was committed at a revision newer
	 * than that request's pinned one, so the handle resolves to nothing there and an unresolvable
	 * handle cannot be reported as running. Poll from a later request, i.e. from a separate Script
	 * console execution.
	 * </p>
	 *
	 * <p>
	 * <b>Who reads the status.</b> A script that applies the access rights of the current account
	 * reads the status only where this account may read the attribute {@code status} of the run, and
	 * a queued run only where it may read the session. With the shipped access policy, these are the
	 * runs of the account itself, and every run for an administrator. For another run, the result is
	 * {@code null}, as for an unknown handle, also while that run is queued. A script without access
	 * checks, such as a scheduler task, reads the status of every run.
	 * </p>
	 *
	 * @param handle
	 *        The string session-id handle returned by {@link #agentChatAsync(String, Object, TLObject)}, an
	 *        {@link AgentSession} directly, an {@link AgentExecution} directly, or a run-id string.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current account.
	 * @return The status name, or {@code null} if the handle cannot be resolved to a run whose
	 *         status the current account may read.
	 */
	public static String agentRunStatus(Object handle, @UsesSecurity boolean usesSecurity) {
		TLObject run = resolveRun(handle, usesSecurity, SimpleBoundCommandGroup.READ, RUN_STATUS_FUNCTION,
			TlAiExecutionFactory.getStatusAgentExecutionAttr());
		if (run instanceof AgentExecution execution) {
			String status = statusName(execution);
			return AgentExecutionStore.ExecutionStatus.WAITING.name().equals(status)
				? AgentExecutionStore.ExecutionStatus.RUNNING.name() : status;
		}
		// A session with no visible execution yet: the run is queued or its recording has not yet
		// propagated to this thread's revision view. This also covers the string session id returned
		// by agentChatAsync, whose background execution only becomes visible in a later request's
		// revision.
		return run != null ? AgentExecutionStore.ExecutionStatus.RUNNING.name() : null;
	}

	private static String statusName(AgentExecution execution) {
		com.top_logic.model.TLClassifier status = execution.getStatus();
		return status != null ? status.getName() : null;
	}

	/**
	 * Returns the final answer of an async agent run once it is
	 * {@link com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus#COMPLETE}.
	 *
	 * <p>
	 * This is symmetric with the synchronous {@link #agentChat(String, Object, TLObject)}, in both
	 * directions: it returns the same final-answer string that {@code agentChat} would have
	 * returned for the run - the persisted {@link AgentExecution#getResponse() response}, not the
	 * transcript - and it raises what {@code agentChat} would have raised. A run that ended in
	 * {@code ERROR}, {@code CANCELLED} or {@code REJECTED} therefore fails here with the recorded
	 * error message rather than reading as an absent answer. Use
	 * {@link #agentRunTranscript(Object, boolean)} for the full conversation log.
	 * </p>
	 *
	 * <p>
	 * For a run that the account may read, {@code null} means only "not finished yet": the handle
	 * resolves to no execution (queued, or not yet visible in this request's revision) or the run is
	 * still {@code RUNNING}. A script that wants to handle a failure instead of failing asks
	 * {@link #agentRunStatus(Object, boolean)} first and reads
	 * {@link #agentRunError(Object, boolean)}; the documented polling shape
	 * ({@code aiAgentRunStatus($h) == "COMPLETE" ? aiAgentRunResult($h) : null}) never reaches the
	 * raise.
	 * </p>
	 *
	 * <p>
	 * <b>Who reads the answer.</b> A script that applies the access rights of the current account
	 * reads the answer only where this account may read the attributes {@code status},
	 * {@code response} and {@code errorMessage} of the run, since the answer, its absence and the
	 * raised failure come from them. With the shipped access policy, these are the runs of the
	 * account itself, and every run for an administrator. For another run, the result is
	 * {@code null}, as for an unknown handle, and a failed run raises nothing. A script without
	 * access checks, such as a scheduler task, reads the answer of every run.
	 * </p>
	 *
	 * @param handle
	 *        The string session-id handle returned by {@link #agentChatAsync(String, Object, TLObject)}, an
	 *        {@link AgentSession} directly, an {@link AgentExecution} directly, or a run-id string.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current account.
	 * @return The final answer text when the run is {@code COMPLETE}, or {@code null} while it is
	 *         not finished or when the current account may not read its answer.
	 * @throws TopLogicException
	 *         If the run ended in a state other than {@code COMPLETE}, carrying the recorded error
	 *         message.
	 */
	public static String agentRunResult(Object handle, @UsesSecurity boolean usesSecurity) {
		AgentExecution execution =
			resolveExecution(handle, usesSecurity, SimpleBoundCommandGroup.READ, RUN_RESULT_FUNCTION,
				TlAiExecutionFactory.getStatusAgentExecutionAttr(),
				TlAiExecutionFactory.getResponseAgentExecutionAttr(),
				TlAiExecutionFactory.getErrorMessageAgentExecutionAttr());
		if (execution == null) {
			return null;
		}
		String statusName = statusName(execution);
		if (statusName == null
			|| AgentExecutionStore.ExecutionStatus.WAITING.name().equals(statusName)
			|| AgentExecutionStore.ExecutionStatus.RUNNING.name().equals(statusName)) {
			return null;
		}
		if (!AgentExecutionStore.ExecutionStatus.COMPLETE.name().equals(statusName)) {
			String message = execution.getErrorMessage();
			if (message != null && !message.isBlank()) {
				throw new TopLogicException(
					I18NConstants.ERROR_RUN_FAILED__KIND_MESSAGE.fill(statusName, message));
			}
			throw new TopLogicException(I18NConstants.ERROR_RUN_WITHOUT_ANSWER__REASON.fill(statusName));
		}
		return execution.getResponse();
	}

	/**
	 * Returns what went wrong in an async agent run, without raising it.
	 *
	 * <p>
	 * This is the error message {@link #agentRunResult(Object, boolean)} would raise: the
	 * provider's own message for a run that failed against the model, the exception message for a
	 * run that failed before or around it, {@code null} for a run that is still going or that
	 * succeeded. Use it when the script wants to record or display the failure rather than be
	 * stopped by it.
	 * </p>
	 *
	 * <p>
	 * <b>Who reads the error.</b> A script that applies the access rights of the current account
	 * reads the error only where this account may read the attribute {@code errorMessage} of the
	 * run. With the shipped access policy,
	 * these are the runs of the account itself, and every run for an administrator. For another
	 * run, the result is {@code null}, as for an unknown handle. A script without access checks,
	 * such as a scheduler task, reads the error of every run.
	 * </p>
	 *
	 * @param handle
	 *        The string session-id handle returned by {@link #agentChatAsync(String, Object, TLObject)}, an
	 *        {@link AgentSession} directly, an {@link AgentExecution} directly, or a run-id string.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current account.
	 * @return The recorded error message, or {@code null} if there is none or the current account
	 *         may not read it.
	 * @see #agentRunStatus(Object, boolean)
	 */
	public static String agentRunError(Object handle, @UsesSecurity boolean usesSecurity) {
		AgentExecution execution =
			resolveExecution(handle, usesSecurity, SimpleBoundCommandGroup.READ, RUN_ERROR_FUNCTION,
				TlAiExecutionFactory.getErrorMessageAgentExecutionAttr());
		if (execution == null) {
			return null;
		}
		String message = execution.getErrorMessage();
		return message == null || message.isBlank() ? null : message;
	}

	/**
	 * Returns the full conversation log (transcript) of an async agent run.
	 *
	 * <p>
	 * The transcript is the serialized per-run conversation log (as produced by
	 * {@link ConversationLogSerializer}). While the run is still {@code RUNNING}, it holds what the
	 * run had recorded when it last started a tool call, asked for an approval or finished an
	 * iteration, and it is {@code null} before that. The complete transcript is written once the run
	 * reaches any terminal state, including {@code ERROR} and {@code CANCELLED}, where the partial
	 * log is the most useful diagnostic. For the agent's final answer alone, use
	 * {@link #agentRunResult(Object, boolean)}.
	 * </p>
	 *
	 * <p>
	 * <b>Who reads the transcript.</b> The transcript holds the arguments and the results of the
	 * tool calls, which the run read with the rights of its owner. A script that applies the access
	 * rights of the current account reads the transcript only where this account may read the
	 * attribute {@code transcriptHtml} of the run, which shows the same turns, as
	 * {@code $run.get(...)} does. With the shipped access
	 * policy, these are the runs of the account itself, and every run for an administrator. For
	 * another run, the result is {@code null}, as for an unknown handle. A script without access
	 * checks, such as a scheduler task, reads the transcript of every run.
	 * </p>
	 *
	 * @param handle
	 *        The string session-id handle returned by {@link #agentChatAsync(String, Object, TLObject)}, an
	 *        {@link AgentSession} directly, an {@link AgentExecution} directly, or a run-id string.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current account.
	 * @return The run's turns as JSON, or {@code null} if the handle cannot be resolved to a run
	 *         whose transcript the current account may read, or no transcript has been recorded yet.
	 */
	public static String agentRunTranscript(Object handle, @UsesSecurity boolean usesSecurity) {
		AgentExecution execution =
			resolveExecution(handle, usesSecurity, SimpleBoundCommandGroup.READ, RUN_TRANSCRIPT_FUNCTION,
				TlAiExecutionFactory.getTranscriptHtmlAgentExecutionAttr());
		if (execution == null) {
			return null;
		}
		List<PersistedTurn> turns = AgentExecutionStore.getInstance().readTurns(execution);
		return turns.isEmpty() ? null : ConversationLogSerializer.dtosToJson(turns);
	}

	/**
	 * Requests cancellation of a running agent run: an async run started with
	 * {@link #agentChatAsync(String, Object, TLObject)}, a chat run, a scheduled run or any other recorded
	 * run. The background subagents of the run stop with it.
	 *
	 * <p>
	 * Cluster-safe: the handle is resolved to its top-level execution and the run's persisted
	 * cancel marker is set and committed - a normal KB write that works from any node, so the node
	 * receiving the cancel need not be the node running the job. The running node sees the marker
	 * within a few seconds, also during a long model call or tool call, and cancels the run, which
	 * then finalizes as {@code CANCELLED}. Cancellation is therefore asynchronous: poll
	 * {@link #agentRunStatus(Object, boolean)} to observe the run reach {@code CANCELLED}.
	 * </p>
	 *
	 * <p>
	 * A no-op for a run that has already reached a terminal state (nothing left to cancel).
	 * </p>
	 *
	 * <p>
	 * <b>Who stops a run.</b> A script that applies the access rights of the current account stops
	 * only a run on whose attribute {@code cancelRequested} this account has the right
	 * {@code Write}. With the shipped access policy, these are the runs of the account itself, and
	 * every run for an administrator. A restricted account, which may only read, cannot stop even
	 * its own run. For another run, the result is {@code false}, as for an unknown handle, and the
	 * run continues. A script without access checks, such as a scheduler task, stops every run. The
	 * application log names the account that stopped a run.
	 * </p>
	 *
	 * @param handle
	 *        The string session-id handle returned by {@link #agentChatAsync(String, Object, TLObject)}, an
	 *        {@link AgentSession} directly, an {@link AgentExecution} directly, or a run-id string.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current account.
	 * @return {@code true} if a still-running run was signalled to cancel; {@code false} if the
	 *         handle could not be resolved to a run that the current account may stop, or the run
	 *         was already terminal.
	 */
	public static boolean agentRunCancel(Object handle, @UsesSecurity boolean usesSecurity) {
		AgentExecution execution =
			resolveExecution(handle, usesSecurity, SimpleBoundCommandGroup.WRITE, RUN_CANCEL_FUNCTION,
				TlAiExecutionFactory.getCancelRequestedAgentExecutionAttr());
		if (execution == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return false;
		}
		return AgentExecutionStore.getInstance().requestCancel(execution);
	}

	/**
	 * Renames a chat session, so that every list showing it follows at once.
	 *
	 * <p>
	 * The write goes through the {@link AgentExecutionStore}, not through the attribute: the store
	 * commits on its writer thread (so this works from a read-only context such as a rendering
	 * expression), bumps the session's {@code lastUpdated} - which is what its list groups by - and
	 * tells every open window of the owner, so a second browser tab updates without waiting for its
	 * next command.
	 * </p>
	 *
	 * <p>
	 * Refuses a session the acting account may not write (the write right on the session, decided
	 * by the model-based security). The check is here and not only in the view
	 * that calls it: a command's input is whatever a channel happens to hold, and this function is
	 * reachable from a scheduler task and the TL-Script console as well.
	 * </p>
	 *
	 * @param session
	 *        The {@code tl.ai.execution:AgentSession} to rename.
	 * @param title
	 *        The new title; must not be blank.
	 * @return The renamed session, so the call can be chained.
	 * @throws TopLogicException
	 *         If {@code session} is not a session, may not be written, or {@code title} is blank.
	 * @see SimpleBoundCommandGroup#WRITE The right checked on the session.
	 */
	public static AgentSession sessionRename(Object session, String title) {
		AgentSession writable = writableSession(session);
		if (title == null || title.isBlank()) {
			throw new TopLogicException(I18NConstants.ERROR_SESSION_TITLE_EMPTY);
		}
		AgentExecutionStore.getInstance().updateTitle(writable, title.trim());
		return writable;
	}

	/**
	 * Deletes a chat session with everything recorded under it, after asking any live run of it to
	 * stop.
	 *
	 * <p>
	 * A run still going on in the session is asked to stop first; the deletion then cascades over
	 * the session's tasks, its interaction requests and its executions. It also tells the open
	 * windows, which is what drops the deleted chat out of a list and out of the window's
	 * in-memory chat state. Deletion cannot be undone. A session that is already gone answers
	 * {@code true} at once: the call wanted it deleted, and it is deleted, so there is nothing
	 * left to delete.
	 * </p>
	 *
	 * <p>
	 * Refuses a session the acting account may not write, for the same reason renaming one does.
	 * </p>
	 *
	 * @param session
	 *        The {@code tl.ai.execution:AgentSession} to delete.
	 * @return Always {@code true}; a refusal is a {@link TopLogicException}, not a {@code false}.
	 * @throws TopLogicException
	 *         If {@code session} is not a session or may not be written.
	 * @see AgentExecutionStore#deleteSession(AgentSession) What the cancelling and the cascade are.
	 * @see #sessionRename(Object, String) The same access check.
	 */
	public static boolean sessionDelete(Object session) {
		AgentSession resolved = unwrapSession(session);
		if (resolved != null && !resolved.tValid()) {
			// The session is already gone, which is what the call wanted; deleting it again would
			// only throw.
			return true;
		}
		AgentExecutionStore.getInstance().deleteSession(writableSession(session));
		return true;
	}

	/**
	 * Deletes one memory the agent kept about a user.
	 *
	 * <p>
	 * The write goes through the {@link AgentExecutionStore}, not through the wrapper: the store
	 * commits on its writer thread (so this works from a read-only context such as a rendering
	 * expression) and tells every open window of the owner, which is what drops the row out of the
	 * memory list without waiting for the next command.
	 * </p>
	 *
	 * <p>
	 * Refuses a memory the acting account may not write (the write right on the memory, decided by
	 * the model-based security). The check is here and not
	 * only in the view that calls it, for the same reason {@link #sessionDelete(Object)} has it
	 * here: a command's input is whatever a channel happens to hold, and this function is reachable
	 * from a scheduler task and the TL-Script console as well.
	 * </p>
	 *
	 * @param memory
	 *        The {@code tl.ai.execution:UserMemory} to delete.
	 * @return Always {@code true}; a refusal is a {@link TopLogicException}, not a {@code false}.
	 * @throws TopLogicException
	 *         If {@code memory} is not a memory or may not be written.
	 * @see SimpleBoundCommandGroup#WRITE The right checked on the memory.
	 */
	public static boolean memoryDelete(Object memory) {
		AgentExecutionStore.getInstance().deleteMemory(writableMemory(memory));
		return true;
	}

	/**
	 * Deletes a document an agent wrote in a conversation.
	 *
	 * <p>
	 * Goes through the {@link AgentExecutionStore} and refuses a document the acting account may
	 * not write, for the reasons {@link #memoryDelete(Object)} gives.
	 * </p>
	 *
	 * @param document
	 *        The {@code tl.ai.execution:GeneratedDocument} to delete.
	 * @return Always {@code true}; a refusal is a {@link TopLogicException}, not a {@code false}.
	 * @throws TopLogicException
	 *         If {@code document} is not such a document or may not be written.
	 * @see SimpleBoundCommandGroup#WRITE The right checked on the document.
	 */
	public static boolean documentDelete(Object document) {
		AgentExecutionStore.getInstance().deleteDocument(writableDocument(document));
		return true;
	}

	/**
	 * What every model of this installation is currently known to be good for.
	 *
	 * <p>
	 * One map per model that is marked; a model nobody has had trouble with is simply absent, so an
	 * empty list means every model is healthy. The keys are {@code model}, {@code cause}
	 * ({@code QUOTA}, {@code CAPACITY} or {@code TRANSIENT}), {@code kind} (the provider error that
	 * produced the mark), {@code terminal} (whether the model is skipped outright rather than
	 * getting one attempt per turn), {@code detail} (the provider's own words), {@code markedAt} and
	 * {@code expiresAt} - the last being absent for a mark that holds until it is reset.
	 * </p>
	 *
	 * <p>
	 * A read for a monitor, so it takes nothing and needs no permission: which models are currently
	 * failing is operational state, not anybody's data.
	 * </p>
	 *
	 * @return One map per live mark, the newest first; never <code>null</code>.
	 */
	public static List<Map<String, Object>> modelHealth() {
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		List<Map<String, Object>> result = new ArrayList<>();
		for (ModelHealthMark mark : LLMProviderService.getInstance().modelHealth().marks()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("model", mark.model());
			row.put("cause", mark.cause().name());
			row.put("kind", mark.kind());
			row.put("terminal", Boolean.valueOf(mark.terminal()));
			row.put("detail", mark.detail());
			row.put("markedAt", mark.markedAt());
			row.put("expiresAt", mark.expiresAt());
			result.add(row);
		}
		return result;
	}

	/**
	 * Every model the configured providers serve, with the metadata the model catalog holds for it.
	 *
	 * <p>
	 * One map per pair of a configured provider and a model it is configured to serve, the providers
	 * and their models in configuration order; a model served by two providers appears twice. The
	 * keys are {@link #MODEL_PROVIDER}, {@link #MODEL_NAME}, {@link #MODEL_ORIGIN} (where the metadata
	 * comes from: the bundled catalog, the updated catalog or a model override of the service
	 * configuration), the limits {@link #MODEL_CONTEXT_WINDOW} and {@link #MODEL_MAX_OUTPUT}, the
	 * prices in US dollars per million tokens {@link #MODEL_INPUT_PRICE}, {@link #MODEL_OUTPUT_PRICE},
	 * {@link #MODEL_CACHE_READ_PRICE} and {@link #MODEL_CACHE_WRITE_PRICE}, the capabilities
	 * {@link #MODEL_REASONING}, {@link #MODEL_TOOL_CALL}, {@link #MODEL_ATTACHMENT} and
	 * {@link #MODEL_STRUCTURED_OUTPUT}, how the reasoning can be controlled
	 * ({@link #MODEL_REASONING_LEVELS}, {@link #MODEL_REASONING_SWITCH},
	 * {@link #MODEL_REASONING_BUDGET} with {@link #MODEL_REASONING_MIN_BUDGET} and
	 * {@link #MODEL_REASONING_MAX_BUDGET}), and {@link #MODEL_KNOWLEDGE_CUTOFF},
	 * {@link #MODEL_RELEASE_DATE} and {@link #MODEL_STATUS}. A value the catalog does not know is
	 * absent. A model the catalog does not describe at all has only a provider and a name: the
	 * service then works without limits and prices for it.
	 * </p>
	 *
	 * <p>
	 * A read for a monitor, so it takes nothing and needs no permission: which models are configured
	 * and what is known about them is operational state, not anybody's data.
	 * </p>
	 *
	 * @return One map per configured model of each provider; empty while the LLM provider service
	 *         is not running.
	 *
	 * @see #modelCatalogStatus()
	 */
	@SideEffectFree
	public static List<Map<String, Object>> modelCatalog() {
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		return modelCatalog(LLMProviderService.getInstance());
	}

	/**
	 * The rows of {@link #modelCatalog()} for the given service.
	 */
	static List<Map<String, Object>> modelCatalog(LLMProviderService service) {
		List<Map<String, Object>> result = new ArrayList<>();
		for (String provider : service.getConfiguredProviderNames()) {
			for (String model : service.getModelsOf(provider)) {
				Map<String, Object> row = new LinkedHashMap<>();
				row.put(MODEL_PROVIDER, provider);
				row.put(MODEL_NAME, model);
				ResolvedModel entry = service.getCatalogEntry(new ModelRef(provider, model));
				if (entry != null) {
					row.put(MODEL_ORIGIN, entry.origin());
					putModelInfo(row, entry.info());
				}
				result.add(row);
			}
		}
		return result;
	}

	private static void putModelInfo(Map<String, Object> row, ModelInfo info) {
		ModelInfo.ModelLimits limits = info.limits();
		if (limits != null) {
			putPositive(row, MODEL_CONTEXT_WINDOW, limits.contextWindow());
			putPositive(row, MODEL_MAX_OUTPUT, limits.maxOutput());
		}
		ModelInfo.ModelCost cost = info.cost();
		if (cost != null) {
			row.put(MODEL_INPUT_PRICE, Double.valueOf(cost.input()));
			row.put(MODEL_OUTPUT_PRICE, Double.valueOf(cost.output()));
			putPresent(row, MODEL_CACHE_READ_PRICE, cost.cacheRead());
			putPresent(row, MODEL_CACHE_WRITE_PRICE, cost.cacheWrite());
		}
		ModelInfo.ModelCapabilities capabilities = info.capabilities();
		if (capabilities != null) {
			row.put(MODEL_REASONING, Boolean.valueOf(capabilities.reasoning()));
			row.put(MODEL_TOOL_CALL, Boolean.valueOf(capabilities.toolCall()));
			row.put(MODEL_ATTACHMENT, Boolean.valueOf(capabilities.attachment()));
			row.put(MODEL_STRUCTURED_OUTPUT, Boolean.valueOf(capabilities.structuredOutput()));
			putReasoningOptions(row, capabilities.reasoningOptions());
		}
		ModelInfo.ModelDates dates = info.dates();
		if (dates != null) {
			putPresent(row, MODEL_KNOWLEDGE_CUTOFF, dates.knowledgeCutoff());
			putPresent(row, MODEL_RELEASE_DATE, dates.releaseDate());
		}
		putPresent(row, MODEL_STATUS, info.status());
	}

	private static void putReasoningOptions(Map<String, Object> row, ModelInfo.ReasoningOptions options) {
		if (options == null) {
			return;
		}
		if (!options.levels().isEmpty()) {
			row.put(MODEL_REASONING_LEVELS, options.levels());
		}
		row.put(MODEL_REASONING_SWITCH, Boolean.valueOf(options.toggle()));
		ModelInfo.TokenBudget budget = options.budget();
		row.put(MODEL_REASONING_BUDGET, Boolean.valueOf(budget != null));
		if (budget != null) {
			putPresent(row, MODEL_REASONING_MIN_BUDGET, toLong(budget.min()));
			putPresent(row, MODEL_REASONING_MAX_BUDGET, toLong(budget.max()));
		}
	}

	private static Long toLong(Integer value) {
		return value == null ? null : Long.valueOf(value.longValue());
	}

	private static void putPositive(Map<String, Object> row, String key, int value) {
		if (value > 0) {
			row.put(key, Long.valueOf(value));
		}
	}

	private static void putPresent(Map<String, Object> row, String key, Object value) {
		if (value != null) {
			row.put(key, value);
		}
	}

	/**
	 * Which model catalog {@link #modelCatalog()} reports from.
	 *
	 * <p>
	 * The keys are {@link #CATALOG_SOURCE} (the copy bundled with the application, or the catalog
	 * an administrator updated and stored in the database), {@link #CATALOG_UPDATED_AT} (when the
	 * updated catalog was downloaded; absent for the bundled copy), {@link #CATALOG_URL} (where the
	 * updated catalog was downloaded from, or for the bundled copy where an update downloads from)
	 * and {@link #CATALOG_INSTALLED_AT} (when the metadata in use was installed in the running
	 * service: at its start, or at the last update or reset).
	 * </p>
	 *
	 * <p>
	 * A read for a monitor, so it takes nothing and needs no permission.
	 * </p>
	 *
	 * @return The status; <code>null</code> while the LLM provider service is not running.
	 *
	 * @see #modelCatalogUpdate()
	 * @see #modelCatalogReset()
	 */
	@SideEffectFree
	public static Map<String, Object> modelCatalogStatus() {
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return null;
		}
		return modelCatalogStatus(LLMProviderService.getInstance());
	}

	/**
	 * The map of {@link #modelCatalogStatus()} for the given service.
	 */
	static Map<String, Object> modelCatalogStatus(LLMProviderService service) {
		return statusMap(service.catalogStatus());
	}

	/**
	 * The map of {@link #modelCatalogStatus()} for the given status.
	 */
	private static Map<String, Object> statusMap(CatalogStatus status) {
		if (status == null) {
			return null;
		}
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(CATALOG_SOURCE, status.source());
		putPresent(result, CATALOG_UPDATED_AT, status.updatedAt() == null ? null : Date.from(status.updatedAt()));
		result.put(CATALOG_URL, status.catalogUrl());
		result.put(CATALOG_INSTALLED_AT, Date.from(status.installedAt()));
		return result;
	}

	/**
	 * Downloads the current model catalog from the catalog URL of the LLM provider service, stores
	 * it in the database and applies it at once.
	 *
	 * <p>
	 * From then on the downloaded catalog applies, also after a restart, completed by the copy
	 * bundled with the application for the models it does not list; the model overrides of the
	 * service configuration still take precedence. A catalog that cannot be downloaded or read
	 * changes nothing. The request goes to the configured catalog URL, which the operation of the
	 * installation must allow.
	 * </p>
	 *
	 * <p>
	 * Administrators only: the catalog decides about the limits and prices of every model of the
	 * installation.
	 * </p>
	 *
	 * @return The status after the update, as {@link #modelCatalogStatus()} reports it.
	 * @throws TopLogicException
	 *         If the acting account does not administer the application, the LLM providers are not
	 *         running, or the catalog cannot be downloaded, read or stored.
	 *
	 * @see #modelCatalogReset()
	 */
	@Label("Update model catalog")
	public static Map<String, Object> modelCatalogUpdate() {
		return statusMap(catalogService().updateCatalog());
	}

	/**
	 * Removes the updated model catalog from the database and applies the copy bundled with the
	 * application again, at once.
	 *
	 * <p>
	 * Administrators only, as {@link #modelCatalogUpdate()}.
	 * </p>
	 *
	 * @return The status after the reset, as {@link #modelCatalogStatus()} reports it.
	 * @throws TopLogicException
	 *         If the acting account does not administer the application, the LLM providers are not
	 *         running, or the stored catalog cannot be removed.
	 */
	@Label("Reset model catalog")
	public static Map<String, Object> modelCatalogReset() {
		return statusMap(catalogService().resetCatalog());
	}

	/**
	 * The running {@link LLMProviderService}, for an administrator changing its model catalog.
	 */
	private static LLMProviderService catalogService() {
		Person actor = TLContext.currentUser();
		if (actor == null || !actor.isAdmin()) {
			throw new TopLogicException(I18NConstants.ERROR_MODEL_CATALOG_NOT_ADMIN);
		}
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			throw new TopLogicException(I18NConstants.ERROR_MODEL_CATALOG_UNAVAILABLE);
		}
		return LLMProviderService.getInstance();
	}

	/**
	 * What the given run cost, in the currency the agent activity monitor shows costs in.
	 *
	 * <p>
	 * A run records its cost in US dollars, the currency of the prices. This converts it into the
	 * application's system currency at the exchange rate of the currency "USD" that was valid on the
	 * day the run started, and leaves it in US dollars while there is no such rate; see
	 * {@link CostConversion}. {@link #costCurrency(Object)} names the currency. The derived attribute
	 * {@code tl.ai.execution:AgentExecution#displayCost} is this function.
	 * </p>
	 *
	 * @param execution
	 *        An agent run ({@code tl.ai.execution:AgentExecution}).
	 * @return The amount; {@code null} for a run that recorded no cost, and for anything else than a
	 *         run.
	 */
	public static Double cost(Object execution) {
		Money shown = shownCost(execution);
		return shown == null ? null : Double.valueOf(shown.amount());
	}

	/**
	 * The ISO 4217 code of the currency {@link #cost(Object)} answers in for the given run: the
	 * system currency, or {@code USD} while no rate of the run's day converts it.
	 *
	 * @param execution
	 *        An agent run ({@code tl.ai.execution:AgentExecution}).
	 * @return The code; {@code null} for a run that recorded no cost.
	 */
	public static String costCurrency(Object execution) {
		Money shown = shownCost(execution);
		return shown == null ? null : shown.currency();
	}

	/**
	 * What the given runs cost together, as text in the number format of the current user.
	 *
	 * <p>
	 * Each run counts with the amount and the currency of {@link #cost(Object)}. Amounts in
	 * different currencies are not added but written one after the other, for example
	 * <code>12.50 EUR + 0.31 USD</code>.
	 * </p>
	 *
	 * @param executions
	 *        The agent runs ({@code tl.ai.execution:AgentExecution}). Anything else is ignored.
	 * @return The text; {@code null} if none of the runs recorded a cost.
	 */
	@Label("Total cost of agent runs")
	public static String costTotal(Collection<?> executions) {
		if (executions == null) {
			return null;
		}
		return CostTotals
			.of(executions.stream().filter(AgentExecution.class::isInstance).map(AgentExecution.class::cast).toList())
			.format(ThreadContext.getLocale());
	}

	private static Money shownCost(Object execution) {
		if (!(execution instanceof AgentExecution run)) {
			return null;
		}
		Double usd = run.getCost();
		if (usd == null) {
			return null;
		}
		return CostConversion.shown(new Money(usd.doubleValue(), Money.USD), run.getStartedAt());
	}

	/**
	 * What the agent activity monitor warns about costs today, in the user's language.
	 *
	 * <p>
	 * While no exchange rate converts US dollars into the system currency today, costs are shown in
	 * US dollars and a money budget is not checked; this says which of the two applies. Nothing
	 * while there is such a rate, or the system currency is US dollars.
	 * </p>
	 *
	 * @return The warning, or {@code null} when there is nothing to warn about.
	 */
	public static String costWarning() {
		if (CostConversion.usdRate(null).isPresent()) {
			return null;
		}
		ResKey1 template = RunLimitSettings.anyMoneyBudget()
			? I18NConstants.COST_NO_RATE_BUDGET_UNCHECKED__CURRENCY
			: I18NConstants.COST_NO_RATE__CURRENCY;
		return Resources.getInstance().getString(template.fill(CostConversion.systemCurrency()));
	}

	/**
	 * Clears what is held against a model, so the next run tries it again.
	 *
	 * <p>
	 * The way out of a sticky {@code QUOTA} mark: a rejected key or an exhausted budget is fixed
	 * outside this application, and nothing in here can notice that it was. An administrator who
	 * has fixed it says so with this.
	 * </p>
	 *
	 * <p>
	 * Administrators only. The marks are what keeps a run off a model that is costing money for
	 * nothing, and clearing them is an operational decision, not a user preference.
	 * </p>
	 *
	 * @param model
	 *        The model to clear, or <code>null</code>/empty to clear every mark.
	 * @return How many marks were dropped - {@code 0} when the model was not marked at all.
	 * @throws TopLogicException
	 *         If the acting account does not administer the application, or the LLM providers are not
	 *         running.
	 */
	public static Double modelHealthReset(String model) {
		Person actor = TLContext.currentUser();
		if (actor == null || !actor.isAdmin()) {
			throw new TopLogicException(I18NConstants.ERROR_MODEL_HEALTH_NOT_ADMIN);
		}
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			throw new TopLogicException(I18NConstants.ERROR_MODEL_HEALTH_UNAVAILABLE);
		}
		ModelAvailability health = LLMProviderService.getInstance().modelHealth();
		if (model == null || model.isBlank()) {
			return SearchExpression.toNumber(health.resetAll());
		}
		return SearchExpression.toNumber(health.reset(model) ? 1 : 0);
	}

	/**
	 * The given value as a {@link UserMemory} the acting account may write.
	 *
	 * <p>
	 * Decided like {@link #writableSession(Object)}: the shipped policy gives the owner
	 * {@link SimpleBoundCommandGroup#WRITE} on their memories, and an administrator passes the
	 * bypass of the model-based security, which makes a {@code <data-list>} over all memories usable
	 * as an administration view.
	 * </p>
	 */
	private static GeneratedDocument writableDocument(Object document) {
		GeneratedDocument resolved = document instanceof GeneratedDocument found ? found : null;
		if (resolved == null && document instanceof Collection<?> many && many.size() == 1) {
			Object only = many.iterator().next();
			resolved = only instanceof GeneratedDocument found ? found : null;
		}
		if (resolved == null) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_DOCUMENT);
		}
		if (!mayWrite(resolved)) {
			throw new TopLogicException(I18NConstants.ERROR_DOCUMENT_WRITE_DENIED);
		}
		return resolved;
	}

	private static UserMemory writableMemory(Object memory) {
		UserMemory resolved = memory instanceof UserMemory found ? found : null;
		if (resolved == null && memory instanceof Collection<?> many && many.size() == 1) {
			Object only = many.iterator().next();
			resolved = only instanceof UserMemory found ? found : null;
		}
		if (resolved == null) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_MEMORY);
		}
		if (!mayWrite(resolved)) {
			throw new TopLogicException(I18NConstants.ERROR_MEMORY_WRITE_DENIED);
		}
		return resolved;
	}

	/**
	 * The given value as an {@link AgentSession}, or <code>null</code> when it is not one.
	 *
	 * <p>
	 * A one-element collection unwraps to its single element, so that a channel that hands over a
	 * list of one still names the session. No ownership check here: the callers decide what to do
	 * with the result.
	 * </p>
	 */
	private static AgentSession unwrapSession(Object session) {
		AgentSession resolved = session instanceof AgentSession found ? found : null;
		if (resolved == null && session instanceof Collection<?> many && many.size() == 1) {
			Object only = many.iterator().next();
			resolved = only instanceof AgentSession found ? found : null;
		}
		return resolved;
	}

	/**
	 * The given value as an {@link AgentSession} the acting account may change.
	 *
	 * <p>
	 * Whether it may is {@link SimpleBoundCommandGroup#WRITE} on the session, decided by the
	 * model-based security: the shipped policy gives it to the owner, an application may give it to
	 * further roles, and an administrator passes the bypass, which makes a {@code <data-list>} over
	 * all sessions usable as an administration view.
	 * </p>
	 */
	private static AgentSession writableSession(Object session) {
		AgentSession resolved = unwrapSession(session);
		if (resolved == null) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_SESSION);
		}
		if (!mayWrite(resolved)) {
			throw new TopLogicException(I18NConstants.ERROR_SESSION_WRITE_DENIED);
		}
		return resolved;
	}

	/**
	 * Whether the acting account may write the given object, as the model-based security decides.
	 */
	private static boolean mayWrite(TLObject object) {
		return ModelAccessRights.getInstance().isAllowed(TLContext.currentUser(), object,
			SimpleBoundCommandGroup.WRITE);
	}

	/**
	 * Resolves an async-run handle to its {@link AgentExecution}, for an account that may perform
	 * the given operation on it.
	 *
	 * <p>
	 * A handle of a session whose run is not recorded (or not visible) yet resolves to
	 * <code>null</code>; see
	 * {@link #resolveRun(Object, boolean, BoundCommandGroup, String, TLStructuredTypePart...)} for
	 * the check.
	 * </p>
	 */
	private static AgentExecution resolveExecution(Object handle, boolean usesSecurity,
			BoundCommandGroup operation, String function, TLStructuredTypePart... attributes) {
		return resolveRun(handle, usesSecurity, operation, function, attributes) instanceof AgentExecution execution
			? execution
			: null;
	}

	/**
	 * Resolves an async-run handle to the object that stands for the run, for an account that may
	 * perform the given operation on it.
	 *
	 * <p>
	 * With the security check of the script on, an object on which the current account may not
	 * perform the operation resolves to <code>null</code>, as an unknown handle does: a handle is no
	 * secret, and an answer of its own would tell which runs exist. The handle functions return
	 * text, which the result filter of TL-Script does not see, so they must check here. The check
	 * is the model-based security and not an owner rule, so that the access policy decides who
	 * reads and who stops a run, and an application can give this right to a role with a grant.
	 * </p>
	 *
	 * <p>
	 * A run is checked on each attribute that the function reads or writes, as
	 * {@code $run.get(...)} and {@code $run.set(...)} are: a grant on the attribute (a
	 * {@code <part>} of the security configuration) decides for it, and without one the right on the
	 * run decides. A session whose run is not visible yet has none of these attributes; it is checked
	 * as a whole.
	 * </p>
	 *
	 * @param usesSecurity
	 *        Whether the calling script is evaluated with the access rights of the current account.
	 *        Without them, as in a scheduler task, every run resolves.
	 * @param operation
	 *        {@link SimpleBoundCommandGroup#READ} to read the run,
	 *        {@link SimpleBoundCommandGroup#WRITE} to stop it.
	 * @param function
	 *        The name of the calling TL-Script function, for the log of a denial.
	 * @param attributes
	 *        The attributes of the run that the function reads or writes.
	 * @return The run, the session of a run that is not visible yet, or <code>null</code>.
	 */
	private static TLObject resolveRun(Object handle, boolean usesSecurity, BoundCommandGroup operation,
			String function, TLStructuredTypePart... attributes) {
		TLObject run = findRun(handle);
		if (run == null || !usesSecurity) {
			return run;
		}
		if (!run.tValid()) {
			// Accessible for nobody, but no denial to log: a channel can still hold a deleted run.
			return null;
		}
		TLModelPart denied = deniedPart(run, operation, attributes);
		if (denied == null) {
			return run;
		}
		// DEBUG and not WARN: a denial is a normal result of the access rights, and a script that
		// polls a handle of another account would otherwise write one line for each call.
		Logger.debug(() -> "Run handle denied: function=" + function + " operation=" + operation.getID()
			+ " on=" + TLModelUtil.qualifiedName(denied) + " run=" + runName(run) + " user=" + actorName(),
			AIScriptFunctions.class);
		return null;
	}

	/**
	 * The attribute of the run, or the type of the session, on which the current account may not
	 * perform the given operation, or <code>null</code> if it may.
	 */
	private static TLModelPart deniedPart(TLObject run, BoundCommandGroup operation,
			TLStructuredTypePart[] attributes) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person actor = TLContext.currentUser();
		if (run instanceof AgentExecution) {
			for (TLStructuredTypePart attribute : attributes) {
				if (!rights.isAllowed(actor, run, attribute, operation)) {
					return attribute;
				}
			}
			return null;
		}
		return rights.isAllowed(actor, run, operation) ? null : run.tType();
	}

	/**
	 * The object an async-run handle names, without any access check.
	 *
	 * <p>
	 * Accepts the string session-id handle returned by {@link #agentChatAsync(String, Object, TLObject)} (its
	 * session's top-level execution is returned), an {@link AgentSession} directly, an
	 * {@link AgentExecution} directly, or a run-id string. A session without a visible top-level
	 * execution stands for its run that is queued. Returns <code>null</code> when the handle cannot
	 * be resolved.
	 * </p>
	 */
	private static TLObject findRun(Object handle) {
		if (handle instanceof AgentExecution execution) {
			return execution;
		}
		if (!AgentExecutionStore.Module.INSTANCE.isActive()) {
			return null;
		}
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = null;
		if (handle instanceof AgentSession found) {
			session = found;
		} else if (handle instanceof String id) {
			// The async handle is a session id (see agentChatAsync). Fall back to a run-id lookup
			// for handles obtained otherwise (e.g. an AgentExecution's run id).
			session = store.findSessionById(id);
			if (session == null) {
				return store.findExecutionByRunId(id);
			}
		}
		if (session == null) {
			return null;
		}
		AgentExecution topLevel = topLevelExecutionOf(store, session);
		return topLevel != null ? topLevel : session;
	}

	/** The name of a run or of a queued session, for a log record. */
	private static String runName(TLObject run) {
		return run instanceof AgentExecution execution
			? execution.getRunId()
			: KBUtils.getWrappedObjectName(run).toString();
	}

	/** The login name of the acting account, for a log record. */
	private static String actorName() {
		Person actor = TLContext.currentUser();
		return actor == null ? "(none)" : actor.getName();
	}

	/**
	 * The session's top-level {@link AgentExecution} - the one whose
	 * {@link AgentExecution#getParentExecution() parentExecution} is <code>null</code> - or
	 * <code>null</code> if none has been recorded (or become visible) yet.
	 *
	 * <p>
	 * A session accrues sub-agent executions (delegation children) in addition to its top-level
	 * run; the handle addresses the run the caller started, which is the top-level one. The most
	 * recent top-level execution is chosen so a re-run of the same session resolves to its latest
	 * run.
	 * </p>
	 */
	private static AgentExecution topLevelExecutionOf(AgentExecutionStore store, AgentSession session) {
		AgentExecution topLevel = null;
		for (AgentExecution execution : store.executionsOf(session)) {
			if (execution.getParentExecution() == null) {
				topLevel = execution;
			}
		}
		return topLevel;
	}

	/**
	 * Creates a kind=SCRIPT {@link AgentSession} for recording a TL-Script agent invocation, or
	 * <code>null</code> when the {@link AgentExecutionStore} is unavailable (the run then
	 * proceeds unrecorded).
	 */
	private static AgentSession createScriptSession(String title) {
		if (!AgentExecutionStore.Module.INSTANCE.isActive()) {
			return null;
		}
		try {
			return AgentExecutionStore.getInstance()
				.createSession(AgentExecutionStore.SessionKind.SCRIPT, currentPerson(), title,
					// Both script entry points run with ToolContext.forCurrentUser(), which auto-approves.
					ApprovalMode.AUTO_APPROVE);
		} catch (RuntimeException ex) {
			Logger.warn("Failed to create script session '" + title + "': " + ex.getMessage(),
				AIScriptFunctions.class);
			return null;
		}
	}

	/**
	 * A message a script passes to a model.
	 *
	 * @param message
	 *        The message as the model gets it.
	 * @param transcript
	 *        The text the transcript records for it.
	 */
	private record InputMessage(Message message, String transcript) {
		// Pure data.
	}

	private static InputMessage userInput(Object content) {
		UserMessage message = createUserMessage(content);
		return new InputMessage(message, transcriptText(content, message));
	}

	private static InputMessage assistantInput(Object content) {
		return new InputMessage(createAssistantMessage(content), assistantText(content));
	}

	/**
	 * Opens the transcript turn for a script-initiated run and records the messages of the script on
	 * it.
	 *
	 * <p>
	 * A turn is a question and its answer. So a user message after an assistant message starts
	 * another turn, and user messages that follow each other are parts of the same question. The last
	 * turn stays open for the answer of the run.
	 * </p>
	 *
	 * <p>
	 * {@link AgentRunner} serializes this run's turns as the execution transcript. The chat UI
	 * starts the turn and sets the user parts before the run so the transcript carries the request;
	 * this mirrors that for the TL-Script entry points, which have no UI. The agent's own turns
	 * (assistant text, tool calls) are appended to the same turn by the log listener wired in
	 * {@link AgentRunner}.
	 * </p>
	 */
	private static void recordInput(ConversationLog log, List<InputMessage> input) {
		for (InputMessage entry : input) {
			Part.TextPart part =
				new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), entry.transcript());
			Turn turn = log.currentTurn();
			if (entry.message() instanceof UserMessage) {
				if (turn == null || !turn.assistantParts().isEmpty()) {
					log.completeTurn();
					turn = log.startTurn();
				}
				List<Part> question = new ArrayList<>(turn.userParts());
				question.add(part);
				turn.setUserParts(question);
			} else {
				if (turn == null) {
					turn = log.startTurn();
				}
				turn.addAssistantPart(part);
				turn.addAnswer(List.of(part.id()));
			}
		}
	}

	/**
	 * Renders a request for the transcript: the text as sent, attachments named rather than
	 * inlined.
	 *
	 * <p>
	 * A document's base64 is nothing the transcript can display and megabytes it would have to
	 * carry, so the transcript records that an attachment was sent, not its bytes.
	 * </p>
	 *
	 * <p>
	 * Package-visible for testing.
	 * </p>
	 *
	 * @param content
	 *        What the script passed.
	 * @param request
	 *        The message {@link #createUserMessage(Object)} made of the content, one part per element.
	 */
	static String transcriptText(Object content, UserMessage request) {
		List<?> elements = elements(content);
		StringBuilder text = new StringBuilder();
		for (int i = 0; i < elements.size(); i++) {
			String rendered = transcriptText(elements.get(i), request.content().get(i));
			if (rendered.isEmpty()) {
				continue;
			}
			if (text.length() > 0) {
				text.append('\n');
			}
			text.append(rendered);
		}
		return text.toString();
	}

	/**
	 * How a single part appears in the transcript: text as it was sent, anything else named.
	 *
	 * <p>
	 * A part kind this does not know is still announced rather than passed over: any
	 * {@link ContentPart} a caller built reaches the message unchanged, so staying silent would
	 * leave a transcript that does not say anything was sent at all.
	 * </p>
	 */
	private static String transcriptText(Object element, ContentPart part) {
		if (part instanceof TextContent content) {
			// The message carries the text of a file as any other text, only the element tells.
			return element instanceof BinaryDataSource file
				? "[Text document: " + nameAndType(file.getName(), textType(file)) + "]"
				: content.text();
		}
		if (part instanceof ImageContent image) {
			return "[Image: " + nameAndType(image.name(), image.mediaType()) + "]";
		}
		if (part instanceof PdfContent pdf) {
			return "[PDF document: " + nameAndType(pdf.name(), pdf.mediaType()) + "]";
		}
		if (part instanceof FileContent file) {
			return "[File: " + nameAndType(file.name(), file.mediaType()) + "]";
		}
		return "[Attachment: " + part.getClass().getSimpleName() + "]";
	}

	private static String textType(BinaryDataSource file) {
		String contentType = file.getContentType();
		return StringServices.isEmpty(contentType) ? "text/plain" : bareMediaType(contentType);
	}

	private static String nameAndType(String name, String mediaType) {
		return StringServices.isEmpty(name) ? mediaType : name + ", " + mediaType;
	}

	/**
	 * The turns of the invocation's ephemeral conversation log, as the execution records them, or
	 * <code>null</code> if they cannot be serialized.
	 */
	private static List<PersistedTurn> scriptTranscript(AgentEnvironment env) {
		try {
			return ConversationLogSerializer.toDtos(env.logListener().log().turns());
		} catch (RuntimeException ex) {
			Logger.warn("Failed to serialize the transcript of a script call: " + ex.getMessage(), ex,
				AIScriptFunctions.class);
			return null;
		}
	}

	private static Person currentPerson() {
		TLContext tlContext = TLContext.getContext();
		return tlContext != null ? tlContext.getPerson() : null;
	}

	/**
	 * Creates a {@link UserMessage} from mixed content (text, images, documents).
	 *
	 * <p>
	 * A {@link List} contributes one part per element, anything else a single part.
	 * </p>
	 *
	 * <p>
	 * Package-visible for testing.
	 * </p>
	 */
	static UserMessage createUserMessage(Object content) {
		List<ContentPart> parts = new ArrayList<>();
		for (Object element : elements(content)) {
			parts.add(createContentPart(element));
		}
		return new UserMessage(UUID.randomUUID().toString(), Instant.now(), parts);
	}

	/** The elements of the content of a message, each of which becomes one part of it. */
	private static List<?> elements(Object content) {
		return content instanceof List<?> list ? list : Collections.singletonList(content);
	}

	/**
	 * Creates the {@link ContentPart} for a single element of a message.
	 *
	 * <p>
	 * An element that already is a {@link ContentPart} is kept unchanged. A caller that built a
	 * {@link PdfContent} or {@link ImageContent} itself has said exactly what the model should
	 * perceive; stringifying it would hand the model base64 as plain text and the document would be
	 * lost even though every provider can send it.
	 * </p>
	 */
	private static ContentPart createContentPart(Object item) {
		if (item instanceof ContentPart part) {
			return part;
		}
		if (item instanceof BinaryDataSource binary) {
			return createBinaryContent(binary);
		}
		return new TextContent(toString(item));
	}

	/**
	 * Creates an {@link AssistantMessage} from content.
	 */
	static AssistantMessage createAssistantMessage(Object content) {
		return new AssistantMessage(
			UUID.randomUUID().toString(),
			Instant.now(),
			List.of(new TextContent(assistantText(content))),
			com.top_logic.ai.core.message.TokenUsage.EMPTY,
			"stop");
	}

	/**
	 * The text of an assistant turn replayed as conversation history.
	 *
	 * <p>
	 * Assistant history stays text, unlike a user message: providers accept only text in that role
	 * (besides the thinking and tool blocks the model produced itself), so an image or a document
	 * there would be refused. A {@link TextContent} handed in by the caller therefore contributes
	 * its text rather than its record representation.
	 * </p>
	 */
	private static String assistantText(Object content) {
		if (content instanceof TextContent text) {
			return text.text();
		}
		if (content instanceof List<?> list) {
			return list.stream()
				.map(AIScriptFunctions::assistantText)
				.collect(Collectors.joining("\n"));
		}
		return toString(content);
	}

	/**
	 * Creates the {@link ContentPart} for a {@link BinaryDataSource} attached to a message.
	 *
	 * <p>
	 * Only what a provider request builder can actually carry is accepted: text is inlined, an image
	 * becomes an {@link ImageContent} data URI and a PDF a {@link PdfContent}, both with the
	 * {@link BinaryDataSource#getName() name} of the data. Every other content type is refused with
	 * an {@link IllegalArgumentException} naming it. It has nowhere to go - the
	 * four builders (Anthropic, Bedrock, Chat Completions, OpenAI Responses) each render exactly
	 * {@link TextContent}, {@link ImageContent} and {@link PdfContent} and silently drop anything
	 * else - so encoding it as base64 inside a text block only hands the model an unreadable blob,
	 * a third longer than the file itself and charged as text the whole way, and the run then fails
	 * far from its cause. Naming the type here is what the caller can act on.
	 * </p>
	 *
	 * <p>
	 * An image is narrowed further, to {@link ImageContent#ACCEPTED_MEDIA_TYPES}: being an image is
	 * not enough to be sendable, and a type outside that set is refused here by name rather than
	 * being built into a payload that only the provider can reject.
	 * </p>
	 *
	 * <p>
	 * The declared content type is not taken at face value when it says nothing: TopLogic documents
	 * {@code application/octet-stream} as the content type of a {@link BinaryDataSource} whose real
	 * one is unknown, which is what a stored or uploaded document carries when nothing recorded it.
	 * Such a payload is identified by its magic bytes, through the same
	 * {@link BinaryPerception#resolveContentType(byte[], String) sniffing} the tool-side perception
	 * path uses, so the two agree on what a given file is. A content type that does say something is
	 * trusted.
	 * </p>
	 *
	 * <p>
	 * Package-visible for testing.
	 * </p>
	 */
	static ContentPart createBinaryContent(BinaryDataSource binary) {
		byte[] bytes;
		try {
			bytes = StreamUtilities.readStreamContents(binary);
		} catch (IOException ex) {
			throw new RuntimeException("Failed to read binary data: " + ex.getMessage(), ex);
		}

		String contentType = BinaryPerception.resolveContentType(bytes, binary.getContentType());
		String mediaType = bareMediaType(contentType);

		if (mediaType.startsWith("text/") || BinaryPerception.isTextLike(mediaType)) {
			// No emptiness check: an empty text file is legitimately empty text. Only a document that
			// has to reach the provider as base64 is refused for having no content.
			return new TextContent(new String(bytes, charsetOf(contentType)));
		}
		if (mediaType.startsWith("image/")) {
			requireContent(binary, bytes, "image");
			// The normalized media type, not the declared content type: a data URI carrying MIME
			// parameters is not one the providers accept, and "image/jpg" is a spelling none of them
			// takes.
			String imageType = ImageContent.normalizeMediaType(mediaType);
			if (!ImageContent.isAccepted(imageType)) {
				throw new IllegalArgumentException("Cannot attach '" + name(binary)
					+ "' to an AI message: " + imageType + " images are not accepted by any provider. "
					+ "Accepted image types are " + ImageContent.acceptedMediaTypes()
					+ ". Convert the file before passing it to the model.");
			}
			return new ImageContent("data:" + imageType + ";base64," + base64(bytes), imageType, binary.getName());
		}
		if (PDF_MEDIA_TYPE.equals(mediaType)) {
			requireContent(binary, bytes, "PDF document");
			return new PdfContent(base64(bytes), PDF_MEDIA_TYPE, binary.getName());
		}
		throw new IllegalArgumentException("Cannot attach '" + name(binary)
			+ "' to an AI message: content type " + contentType + " is not supported. A message can "
			+ "carry text, images and PDF documents; no provider accepts anything else. Extract the "
			+ "text of the file, or convert it, before passing it to the model.");
	}

	private static String base64(byte[] bytes) {
		return Base64.getEncoder().encodeToString(bytes);
	}

	/**
	 * Refuses an empty payload, which is no document however it was declared.
	 *
	 * <p>
	 * {@link PdfContent} rejects empty data outright and a provider rejects an empty image, so the
	 * alternative to this is the same failure without the file name that explains it.
	 * </p>
	 */
	private static void requireContent(BinaryDataSource binary, byte[] bytes, String kind) {
		if (bytes.length == 0) {
			throw new IllegalArgumentException("Cannot attach '" + name(binary)
				+ "' to an AI message: it is declared as a " + kind + " but has no content.");
		}
	}

	private static String name(BinaryDataSource binary) {
		String name = binary.getName();
		return StringServices.isEmpty(name) ? "unnamed attachment" : name;
	}

	/** The content type without its MIME parameters, lower-cased. */
	private static String bareMediaType(String contentType) {
		int semicolon = contentType.indexOf(';');
		String base = semicolon < 0 ? contentType : contentType.substring(0, semicolon);
		return base.trim().toLowerCase(Locale.ROOT);
	}

	/**
	 * Extracts the charset from a MIME type string, defaulting to UTF-8.
	 *
	 * <p>
	 * A charset the JVM does not know falls back to UTF-8 as well: a name the sender got wrong must
	 * not fail the whole script call.
	 * </p>
	 */
	private static Charset charsetOf(String contentType) {
		try {
			jakarta.activation.MimeType mimeType = new jakarta.activation.MimeType(contentType);
			String charset = mimeType.getParameter("charset");
			return charset == null ? StandardCharsets.UTF_8 : Charset.forName(charset);
		} catch (jakarta.activation.MimeTypeParseException | IllegalArgumentException ex) {
			return StandardCharsets.UTF_8;
		}
	}

	/**
	 * Converts content to string, handling various types.
	 */
	private static String toString(Object content) {
		if (content instanceof String) {
			return (String) content;
		}
		return content != null ? content.toString() : "";
	}
}
